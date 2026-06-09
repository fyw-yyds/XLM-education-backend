package com.tianji.learning.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.tianji.api.client.course.CourseClient;
import com.tianji.api.dto.course.CourseFullInfoDTO;
import com.tianji.api.dto.leanring.LearningLessonDTO;
import com.tianji.api.dto.leanring.LearningRecordDTO;
import com.tianji.common.exceptions.BizIllegalException;
import com.tianji.common.exceptions.DbException;
import com.tianji.common.utils.BeanUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.learning.domain.dto.LearningRecordFormDTO;
import com.tianji.learning.domain.po.LearningLesson;
import com.tianji.learning.domain.po.LearningRecord;
import com.tianji.learning.enums.LessonStatus;
import com.tianji.learning.enums.SectionType;
import com.tianji.learning.mapper.LearningRecordMapper;
import com.tianji.learning.service.ILearningLessonService;
import com.tianji.learning.service.ILearningRecordService;
import com.tianji.learning.utils.LearningRecordDelayTaskHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * <p>
 * 学习记录表 服务实现类
 * </p>
 *
 * @author auth
 * @since 2026-04-11
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class LearningRecordServiceImpl extends ServiceImpl<LearningRecordMapper, LearningRecord> implements ILearningRecordService {

    private final ILearningLessonService learningLessonService;

    private final CourseClient courseClient;
    private final LearningRecordDelayTaskHandler taskHandler;
    @Override
    public LearningLessonDTO queryLearningRecordByCourse(Long courseId) {
        //1 获取当前登录用户
        Long userId = UserContext.getUser();

        //2 获取课程
        LearningLesson lesson = learningLessonService.queryByUserIdAanCourserId(userId, courseId);
        if (lesson == null){
            log.debug("{}用户没有过购买{}课程",userId,courseId);
            return null;
        }

        //3 根据课程id获取学习进度信息
        List<LearningRecord> recordList = lambdaQuery()
                .eq(LearningRecord::getUserId, userId)
                .eq(LearningRecord::getLessonId, lesson.getId())
                .list();
        List<LearningRecordDTO> list = BeanUtils.copyList(recordList, LearningRecordDTO.class);

        //4 拼接dto返回
        LearningLessonDTO learningLessonDTO = new LearningLessonDTO();
        learningLessonDTO.setId(lesson.getId());
        learningLessonDTO.setLatestSectionId(lesson.getLatestSectionId());
        learningLessonDTO.setRecords(list);

        return learningLessonDTO;
    }

    @Override
    @Transactional
    public void addLearningRecord(LearningRecordFormDTO recordDTO) {
        //1 获取当前用户
        Long userId = UserContext.getUser();

        //2 处理学习记录
        SectionType sectionType = recordDTO.getSectionType();
        boolean finished = false;
        //2.1 处理视频
        if (sectionType == SectionType.VIDEO){
            handleVideoRecord(userId,recordDTO);
        }else{
            //2.2 处理考试
           finished = handleExamRecord(userId,recordDTO);
        }

        if (!finished){
            // 不是第一次学完，无需任何操作
            return;
        }

        //3 处理课表信息
        handleLearningLessonChanges(recordDTO);
    }

    private void handleLearningLessonChanges(LearningRecordFormDTO recordDTO) {
        //1 查询课表
        LearningLesson lesson = learningLessonService.getById(recordDTO.getLessonId());
        if (lesson == null){
            throw new BizIllegalException("课程不存在，无法更新数据");
        }

        //2 判断是否有新的完成小节
        boolean allLearning = false;
            //3 如果有，则查询课程数据
            CourseFullInfoDTO cInf = courseClient.getCourseInfoById(lesson.getCourseId(), false, false);
        if (cInf == null) {
            throw new BizIllegalException("课程不存在，无法更新数据！");
        }
            //4 比较课程是否全部学完，已学完小节 >= 课程总小节
            allLearning =  lesson.getLearnedSections() + 1 >= cInf.getSectionNum();


        //5 更新课表
        learningLessonService.lambdaUpdate()
                .set(lesson.getLearnedSections() == 0,LearningLesson::getStatus, LessonStatus.LEARNING.getValue())
                .setSql("learned_sections = learned_sections + 1")
                .set(allLearning,LearningLesson::getStatus,LessonStatus.FINISHED.getValue())
                .set(LearningLesson::getUpdateTime,recordDTO.getCommitTime())
                .eq(LearningLesson::getId,lesson.getId())
                .update();
    }

    private boolean handleExamRecord(Long userId, LearningRecordFormDTO recordDTO) {
        // 新增学习记录
        LearningRecord learningRecord = BeanUtils.copyBean(recordDTO, LearningRecord.class);
        learningRecord.setUserId(userId);
        learningRecord.setFinished(true);
        learningRecord.setFinishTime(recordDTO.getCommitTime());

        boolean success = save(learningRecord);
        if (!success){
            throw new DbException("新增考试记录失败!");
        }

        return true;
    }

    private boolean handleVideoRecord(Long userId, LearningRecordFormDTO recordDTO) {
        //1 判断记录是否存在
        LearningRecord one = queryOldRecord(recordDTO.getLessonId(),recordDTO.getSectionId());

        if (one == null){
            //2 不存在新增学习记录
            LearningRecord learningRecord = BeanUtils.copyBean(recordDTO, LearningRecord.class);
            learningRecord.setUserId(userId);

            boolean success = save(learningRecord);
            if (!success){
                throw new DbException("新增视频记录失败!");
            }
            return false;
        }
            //3 存在，更新学习记录
            //4 是否第一次学完（旧状态是未完成，本次播放进度超50%）
            boolean finished = !one.getFinished() && recordDTO.getMoment() * 2 >= recordDTO.getDuration();
            if (!finished){
                // 缓存到redis并提交延迟检查任务
                LearningRecord record = new LearningRecord();
                record.setLessonId(recordDTO.getLessonId());
                record.setSectionId(recordDTO.getSectionId());
                record.setMoment(recordDTO.getMoment());
                record.setFinished(one.getFinished());
                record.setId(one.getId());
                taskHandler.addLearningRecordTask(one);
                // 不是第一次学完
                return false;
            }
            boolean success = lambdaUpdate()
                        .set(LearningRecord::getMoment, recordDTO.getMoment())
                        .set(LearningRecord::getFinished, true)
                        .set(LearningRecord::getFinishTime, recordDTO.getCommitTime())
                        .eq(LearningRecord::getId,one.getId())
                        .update();
                if (!success){
                    throw new DbException("修改视频记录失败!");
                }
                // 清理redis缓存
        taskHandler.clearCache(recordDTO.getLessonId(), recordDTO.getSectionId());
            // 是第一次学完
            return true;
        }

    private LearningRecord queryOldRecord(Long lessonId, Long sectionId) {
        //1 查询缓存中是否存在
        LearningRecord recordCache = taskHandler.readRecordCache(lessonId, sectionId);
        if (recordCache != null){
            return recordCache;
        }
        //2 查询数据库中是否存在
        LearningRecord record = lambdaQuery()
                .eq(LearningRecord::getLessonId, lessonId)
                .eq(LearningRecord::getSectionId, sectionId)
                .one();

        //3 写入缓存
        if (record != null) {
            taskHandler.writeRecordCache(record);
        }
        return record;
    }
}


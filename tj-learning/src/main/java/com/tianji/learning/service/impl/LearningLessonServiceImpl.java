package com.tianji.learning.service.impl;

// 略

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.injector.methods.SelectList;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.tianji.api.client.course.CatalogueClient;
import com.tianji.api.client.course.CourseClient;
import com.tianji.api.dto.IdAndNumDTO;
import com.tianji.api.dto.course.CataSimpleInfoDTO;
import com.tianji.api.dto.course.CourseFullInfoDTO;
import com.tianji.api.dto.course.CourseSimpleInfoDTO;
import com.tianji.common.domain.dto.PageDTO;
import com.tianji.common.domain.query.PageQuery;
import com.tianji.common.exceptions.BadRequestException;
import com.tianji.common.utils.*;
import com.tianji.learning.domain.po.LearningLesson;
import com.tianji.learning.domain.po.LearningRecord;
import com.tianji.learning.domain.vo.LearningLessonVO;
import com.tianji.learning.domain.vo.LearningPlanPageVO;
import com.tianji.learning.domain.vo.LearningPlanVO;
import com.tianji.learning.enums.LessonStatus;
import com.tianji.learning.enums.PlanStatus;
import com.tianji.learning.mapper.LearningLessonMapper;
import com.tianji.learning.mapper.LearningRecordMapper;
import com.tianji.learning.service.ILearningLessonService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.naming.Context;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@SuppressWarnings("ALL")
@Service
@RequiredArgsConstructor
@Slf4j
public class LearningLessonServiceImpl extends ServiceImpl<LearningLessonMapper, LearningLesson> implements ILearningLessonService {

    private final CourseClient courseClient;

    private final CatalogueClient catalogueClient;

    private final LearningRecordMapper learningRecordMapper;

    @Override
    @Transactional
    public void addUserLessons(Long userId, List<Long> courseIds) {
        // 1.查询课程有效期
        List<CourseSimpleInfoDTO> cInfoList = courseClient.getSimpleInfoList(courseIds);
        if (CollUtils.isEmpty(cInfoList)) {
            // 课程不存在，无法添加
            log.error("课程信息不存在，无法添加到课表");
            return;
        }
        // 2.循环遍历，处理LearningLesson数据
        List<LearningLesson> list = new ArrayList<>(cInfoList.size());
        for (CourseSimpleInfoDTO cInfo : cInfoList) {
            LearningLesson lesson = new LearningLesson();
            // 2.1.获取过期时间
            Integer validDuration = cInfo.getValidDuration();
            if (validDuration != null && validDuration > 0) {
                LocalDateTime now = LocalDateTime.now();
                lesson.setCreateTime(now);
                lesson.setExpireTime(now.plusMonths(validDuration));
            }
            // 2.2.填充userId和courseId
            lesson.setUserId(userId);
            lesson.setCourseId(cInfo.getId());
            list.add(lesson);
        }
        // 3.批量新增
        saveBatch(list);
    }

    @Override
    public PageDTO<LearningLessonVO> queryMyLesson(PageQuery query) {
        //1 获取当前用户
        Long userId = UserContext.getUser();
        //2 分页查询
        Page<LearningLesson> page = lambdaQuery()
                .eq(LearningLesson::getUserId,userId)
                .page(query.toMpPage("latest_learn_time",true));
        List<LearningLesson> records = page.getRecords();
        if (CollUtils.isEmpty(records)){
            return PageDTO.empty(page);
        }
        //3 查询课程信息
        Map<Long, CourseSimpleInfoDTO> cMap = queryCourseSimpleInfoList(records);

        //4 封装vo返回
        List<LearningLessonVO> list = new ArrayList<>();
        for (LearningLesson r : records) {
            // 将课表的共性属性拷贝给vo
            LearningLessonVO lessonVO = BeanUtils.copyBean(r, LearningLessonVO.class);
            // 根据课程id获取课程信息。填充到vo
            CourseSimpleInfoDTO cInfo = cMap.get(r.getCourseId());
            lessonVO.setCourseName(cInfo.getName());
            lessonVO.setCourseCoverUrl(cInfo.getCoverUrl());
            lessonVO.setSections(cInfo.getSectionNum());
            list.add(lessonVO);
        }
        return PageDTO.of(page,list);
    }

    @Override
    public LearningLessonVO queryMyCurrentLesson() {
        //1 获取当前用户
        Long userId = UserContext.getUser();

        //2 查询用户正在学习的课程信息
        LearningLesson lesson = lambdaQuery()
                .eq(LearningLesson::getUserId, userId)
                .eq(LearningLesson::getStatus, LessonStatus.LEARNING.getValue())
                .orderByAsc(LearningLesson::getLatestLearnTime)
                .last("LiMIT 1")
                .one();
        if (lesson == null){
            log.debug("当前没有正在学习的课程");
            return null;
        }
        LearningLessonVO vo = BeanUtils.copyBean(lesson, LearningLessonVO.class);

        //3 获取课程信息填充vo
        CourseFullInfoDTO course =
                courseClient.getCourseInfoById(lesson.getCourseId(),false,false);
        if (course == null){
            throw new BadRequestException("课程不存在");
        }
        vo.setCourseCoverUrl(course.getCoverUrl());
        vo.setCourseName(course.getName());
        vo.setSections(course.getSectionNum());
        // 获取课程总数量
        Long count = lambdaQuery()
                .eq(LearningLesson::getUserId,userId)
                .count();
        vo.setCourseAmount(count.intValue());

        //4 查询章节信息
        List<CataSimpleInfoDTO> list = catalogueClient
                .batchQueryCatalogue(Collections.singleton(lesson.getLatestSectionId()));
        if (!CollUtils.isEmpty(list)){
            CataSimpleInfoDTO csd = list.get(0);
            vo.setLatestSectionName(csd.getName());
            vo.setLatestSectionIndex(csd.getCIndex());
        }

        return vo;
    }

    @Override
    public LearningLessonVO getStatusById(Long courseId) {
        Long userId = UserContext.getUser();
        //1 查询课程
        LearningLesson lesson = lambdaQuery()
                .eq(LearningLesson::getUserId, userId)
                .eq(LearningLesson::getCourseId, courseId)
                .one();
        if (lesson == null){
            log.debug("当前用户${}没有购买${}此课程：", userId, courseId);
            return null;
        }
        //2 填充vo并还会
        LearningLessonVO lessonVO = BeanUtils.copyBean(lesson, LearningLessonVO.class);

        return lessonVO;
    }

    @Override
    public void deleteByCourserId(Long courseId,Long userId) {
        //1.判断当前登录用户id是否为null
        //调用这个方法有两种情况：
        //                      用户直接删除已失效的课程 -> 在controller中调用，没有获取用户id，只传了null值
        //                      用户退款后触发课表自动删除 -> 在listener中调用，直接获取了OrderBasicDTO中的用户id
        //listenCourseRefund已有健壮性判断，这里目的是在直接删除已失效的课程时，获取用户id
        if (userId == null){
            userId = UserContext.getUser();
        }

        lambdaUpdate()
                .eq(LearningLesson::getUserId,userId)
                .eq(LearningLesson::getCourseId,courseId)
                .remove();

    }

    @Override
    public Long isLessonValid(Long courseId) {
        Long user = UserContext.getUser();
        /*查询当前用户的课表中的此课程*/
        LearningLesson one =
                lambdaQuery().eq(LearningLesson::getUserId, user)
                        .eq(LearningLesson::getCourseId, courseId)
                        .one();//联合唯一索引，唯一
        if (one == null){
            return null;
        }
        /*判断是否过期*/
        LocalDateTime expireTime = one.getExpireTime();
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(expireTime)) {//“当前时间” 在 “过期时间” 之前便是没有过期
            return one.getId(); //返回当前这段课表的id
        }
        //这里我们可以直接返回空代表已过期
        return null;
    }

    @Override
    public Integer countLearningLessonByCourse(Long courseId) {
        Long count = lambdaQuery()
                .eq(LearningLesson::getCourseId, courseId)
                .in(LearningLesson::getStatus,
                        LessonStatus.LEARNING.getValue(),
                        LessonStatus.NOT_BEGIN.getValue())
                .count();
        return count != null ? count.intValue() : 0;
    }

    @Override
    public LearningLesson queryByUserIdAanCourserId(Long userId, Long courseId) {

        return lambdaQuery()
                .eq(LearningLesson::getUserId, userId)
                .eq(LearningLesson::getCourseId, courseId)
                .one();
    }

    @Override
    public void createLearningPlans(Long courseId, Integer freq) {
        //1 获取当前登录用户
        Long userId = UserContext.getUser();
        //2 查询课程
        LearningLesson learningLesson = queryByUserIdAanCourserId(userId, courseId);
        AssertUtils.isNotNull(learningLesson,"数据传输错误，未找到课程");
        //3 修改每周学习频率
        LearningLesson l = new LearningLesson();
        l.setId(learningLesson.getId());
        if (learningLesson.getPlanStatus() == PlanStatus.NO_PLAN){
            l.setPlanStatus(PlanStatus.PLAN_RUNNING);
        }
        l.setWeekFreq(freq);
        updateById(l);
    }

    @Override
    public LearningPlanPageVO queryMyLearningPlans(PageQuery page) {
        LearningPlanPageVO result = new LearningPlanPageVO();
        //1 查询当前登录用户
        Long userId = UserContext.getUser();
        //2 获取本周起始时间
        LocalDate now = LocalDate.now();
        LocalDateTime begin = DateUtils.getWeekBeginTime(now);
        LocalDateTime end = DateUtils.getWeekEndTime(now);
        //3 查询总的学习计划
        //3.1 本周总的学习小节数量
        Long weekFinsh = learningRecordMapper.selectCount(new LambdaQueryWrapper<LearningRecord>()
                .eq(LearningRecord::getUserId, userId)
                .eq(LearningRecord::getFinished, true)
                .gt(LearningRecord::getFinishTime, begin)
                .lt(LearningRecord::getCreateTime, end)
        );
        int IweekFinsh = weekFinsh.intValue();
        result.setWeekFinished(IweekFinsh);

        //3.2.本周总的计划学习小节数量
        Integer totalPlan = getBaseMapper().queryTotalPlan(userId);
        result.setWeekTotalPlan(totalPlan);

        // TODO 3.3.本周学习积分

        //4 查询每个课程的学习计划
        //4.1.分页查询课表以及学习计划的信息
        Page<LearningLesson> lessonPage = lambdaQuery()
                .eq(LearningLesson::getUserId, userId)
                .eq(LearningLesson::getPlanStatus, PlanStatus.PLAN_RUNNING)
                .in(LearningLesson::getStatus, LessonStatus.LEARNING, LessonStatus.NOT_BEGIN)
                .page(page.toMpPage("latest_learn_time", false));
        List<LearningLesson> records = lessonPage.getRecords();
        if (records == null){
            return result;
        }

        //4.2.查询课表对应的课程信息
        Map<Long, CourseSimpleInfoDTO> cmap = queryCourseSimpleInfoList(records);

        //4.3.课程本周已经学习小节数量
        List<IdAndNumDTO> list = learningRecordMapper.queryLearningSections(userId, begin, end);
        Map<Long, Integer> countMap = IdAndNumDTO.toMap(list);

        //4.4.封装数据返回vo
        List<LearningPlanVO> voList = new ArrayList<>(records.size());
        for (LearningLesson r : records) {
            // 4.4.1 拷贝基本信息
            LearningPlanVO vo = BeanUtils.copyBean(r, LearningPlanVO.class);

            //4.4.2 封装课程信息
            CourseSimpleInfoDTO cinfo = cmap.get(r.getCourseId());
            if (cinfo != null){
                vo.setCourseName(cinfo.getName());
                vo.setSections(cinfo.getSectionNum());
            }

            //4.4.3 每个课程的本周已学习小节数量
            vo.setWeekLearnedSections(countMap.getOrDefault(r.getId(),0));
            voList.add(vo);
        }

        return result.pageInfo(lessonPage.getTotal(),lessonPage.getPages(),voList);
    }

    //    从课表信息的课程id获取课程信息并转换未map
    private Map<Long,CourseSimpleInfoDTO> queryCourseSimpleInfoList(List<LearningLesson> records) {
        Set<Long> Cids = records.stream().map(LearningLesson::getCourseId).collect(Collectors.toSet());
        List<CourseSimpleInfoDTO> cInfoList = courseClient.getSimpleInfoList(Cids);
        if (CollUtils.isEmpty(cInfoList)) {
            // 课程不存在，无法添加
            throw new BadRequestException("课程信息不存在！");
        }
        // 把课程集合处理成Map，key是courseId，值是course本身
        Map<Long, CourseSimpleInfoDTO> simpleInfoDTOMap = cInfoList.stream()
                .collect(Collectors.toMap(CourseSimpleInfoDTO::getId, c -> c));

        return simpleInfoDTOMap;
    }
}
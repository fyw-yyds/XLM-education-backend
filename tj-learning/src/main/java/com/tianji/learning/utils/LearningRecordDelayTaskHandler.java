package com.tianji.learning.utils;

import com.tianji.common.utils.JsonUtils;
import com.tianji.common.utils.StringUtils;
import com.tianji.learning.domain.po.LearningLesson;
import com.tianji.learning.domain.po.LearningRecord;
import com.tianji.learning.mapper.LearningRecordMapper;
import com.tianji.learning.service.ILearningLessonService;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.DelayQueue;

@Slf4j
@Component
@RequiredArgsConstructor
public class LearningRecordDelayTaskHandler {


    private final StringRedisTemplate stringRedisTemplate;
    private final DelayQueue<DelayTask<recordTaskData>> queue = new DelayQueue<>();
    private final LearningRecordMapper learningRecordMapper;
    private final ILearningLessonService learningLessonService;

    private final String RECORD_KEY_TEMPLATE = "Learning:record:{}";
    private static volatile Boolean begin = true;

    @PostConstruct // 在spring构建完成后加载此方法
    public void init(){
        // 调用一个线程异步执行，
        CompletableFuture.runAsync(this :: handleDelayTask);
    }

    public void destroy(){
        begin = false;
        log.debug("延迟任务停止执行！");
    }

    public void handleDelayTask(){
        while(begin) {
            try {
                //1 获取到期的延时任务
                DelayTask<recordTaskData> take = queue.take();
                recordTaskData taskData = take.getData();
                //2 查询redis缓存
                LearningRecord record = readRecordCache(taskData.LessonId, taskData.sectionId);
                if (record == null){
                    continue;
                }
                //3 比较moment
                if (!Objects.equals(record.getMoment(),taskData.moment)){
                    //4.1 不一致，说明用户还在持续提交播放进度，放弃旧数据
                    continue;
                }
                //4.2 一致，持久化数据到数据库
                //4.2.1 更新学习计划中对moment值
                record.setFinished(null);
                learningRecordMapper.updateById(record);

                //4.2.2 更新课程表中的最近学习信息
                LearningLesson learningLesson = new LearningLesson();
                learningLesson.setId(taskData.getLessonId());
                learningLesson.setLatestSectionId(taskData.getSectionId());
                learningLesson.setLatestLearnTime(LocalDateTime.now());
                learningLessonService.updateById(learningLesson);

            } catch (InterruptedException e) {
                log.debug("处理延时任务是发生异常：{}",e);
            }
        }
    }

    public void addLearningRecordTask(LearningRecord record){
        //1 添加数据到缓存
        writeRecordCache(record);
        //2 提交延迟任务到延迟队列
        queue.add(new DelayTask<>(new recordTaskData(record),Duration.ofSeconds(20)));

    }

    public void writeRecordCache(LearningRecord record) {
        log.debug("开始写入缓存");
        try {
            //1 数据类型转换
            String recordJson = JsonUtils.toJsonStr(new recordCacheData(record));

            //2 写入缓存
            String key = StringUtils.format(RECORD_KEY_TEMPLATE,record.getId());
            stringRedisTemplate.opsForHash().put(key,record.getSectionId().toString(),recordJson);

            //3 添加缓存过期时间
            stringRedisTemplate.expire(key, Duration.ofMinutes(1));
        } catch (Exception e) {
            log.debug("缓存写入失败：{}",e);
            throw new RuntimeException(e);
        }

    }

    public LearningRecord readRecordCache(Long LessonId,Long SectionId){
        try {
            //1 获取缓存数据
            String key = StringUtils.format(RECORD_KEY_TEMPLATE,LessonId);
            Object o = stringRedisTemplate.opsForHash().get(key, SectionId.toString());
            if (o == null){
                return null;
            }

            //2 数据校验并反序列化数据
            LearningRecord Record = JsonUtils.toBean(o.toString(), LearningRecord.class);
            return Record;
        } catch (Exception e) {
            log.debug("数据查询失败");
            return null;
        }
    }

    public void clearCache(Long LessonId,Long SectionId){
        // 删除缓存
        String key = StringUtils.format(RECORD_KEY_TEMPLATE,LessonId);
        stringRedisTemplate.opsForHash().delete(key,SectionId.toString());
    }



    @Data
    @NoArgsConstructor
    private static class recordCacheData{
        private Long id;
        private Integer moment;
        private Boolean finished;

        public recordCacheData(LearningRecord record) {
            this.id = record.getId();
            this.moment = record.getMoment();
            this.finished = record.getFinished();
        }
    }

    @Data
    @NoArgsConstructor
    private static class recordTaskData{
        private Long LessonId;
        private Long sectionId;
        private Integer moment;

        public recordTaskData(LearningRecord record) {
            this.LessonId = record.getLessonId();
            this.sectionId = record.getSectionId();
            this.moment = record.getMoment();
        }
    }
}

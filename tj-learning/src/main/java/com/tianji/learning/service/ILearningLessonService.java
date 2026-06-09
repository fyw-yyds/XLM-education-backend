package com.tianji.learning.service;

import com.tianji.common.domain.dto.PageDTO;
import com.tianji.common.domain.query.PageQuery;
import com.tianji.learning.domain.po.LearningLesson;
import com.baomidou.mybatisplus.extension.service.IService;
import com.tianji.learning.domain.vo.LearningLessonVO;
import com.tianji.learning.domain.vo.LearningPlanPageVO;

import java.util.List;

/**
 * <p>
 * 学生课程表 服务类
 * </p>
 *
 * @author auth
 * @since 2026-04-09
 */
public interface ILearningLessonService extends IService<LearningLesson> {

    void addUserLessons(Long userId, List<Long> courseIds);

    PageDTO<LearningLessonVO> queryMyLesson(PageQuery pageQuery);

    LearningLessonVO queryMyCurrentLesson();

    LearningLessonVO getStatusById(Long courseId);

    void deleteByCourserId(Long courseId,Long userId);

    Long isLessonValid(Long courseId);

    Integer countLearningLessonByCourse(Long courseId);

    LearningLesson queryByUserIdAanCourserId(Long userId, Long courseId);

    void createLearningPlans(Long courseId, Integer freq);

    LearningPlanPageVO queryMyLearningPlans(PageQuery pageQuery);
}

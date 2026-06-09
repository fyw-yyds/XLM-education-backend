package com.tianji.learning.controller;


import com.tianji.common.domain.dto.PageDTO;
import com.tianji.common.domain.query.PageQuery;
import com.tianji.common.utils.UserContext;
import com.tianji.learning.domain.dto.LearningPlanDTO;
import com.tianji.learning.domain.vo.LearningLessonVO;
import com.tianji.learning.domain.vo.LearningPlanPageVO;
import com.tianji.learning.service.ILearningLessonService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;

/**
 * <p>
 * 学生课程表 前端控制器
 * </p>
 *
 * @author auth
 * @since 2026-04-09
 */
@RestController
@RequestMapping("/lessons")
@RequiredArgsConstructor
@Api("我的课表相关接口")
public class LearningLessonController {

    private final ILearningLessonService lessonService;

    //
    @GetMapping("/page")
    @ApiOperation("分页查询接口")
    public PageDTO<LearningLessonVO> queryMyLesson(PageQuery pageQuery){
        return lessonService.queryMyLesson(pageQuery);
    }

    @GetMapping("/now")
    @ApiOperation("查询我最近正在学习的课程")
    public LearningLessonVO queryMyCurrentLesson(){
        return lessonService.queryMyCurrentLesson();
    }

    @GetMapping("/{courseId}")
    @ApiOperation("根据id查询指定课程的学习状态")
    public LearningLessonVO getStatusById(@PathVariable("courseId") Long courseId){
        return lessonService.getStatusById(courseId);
    }

    @DeleteMapping("/courseId")
    @ApiOperation("删除课表中的某课程")
    public void deleteByCourserId(@PathVariable("courseId") Long courseId){
        lessonService.deleteByCourserId(courseId, UserContext.getUser());

    }

    @GetMapping("/{courseId}/valid")
    @ApiOperation("校验当前用户是否可以学习当前课程")
    public Long isLessonValid(@PathVariable("courseId") Long courseId){
        return lessonService.isLessonValid(courseId);
    };



    @GetMapping("/{courseId}/count")
    @ApiOperation("统计课程学习人数")
    public Integer countLearningLessonByCourse(@PathVariable("courseId") Long courseId){
        return lessonService.countLearningLessonByCourse(courseId);
    }

    @PostMapping("/plans")
    @ApiOperation("创建学习计划")
    public void createLearningPlans(@Valid @RequestBody LearningPlanDTO learningPlanDTO){
        lessonService.createLearningPlans(learningPlanDTO.getCourseId(),learningPlanDTO.getFreq());
        return;
    }

    @GetMapping("/plans")
    @ApiOperation("查询我的学习计划")
    public LearningPlanPageVO queryMyLearningPlans(PageQuery pageQuery){
        return lessonService.queryMyLearningPlans(pageQuery);
    }
}


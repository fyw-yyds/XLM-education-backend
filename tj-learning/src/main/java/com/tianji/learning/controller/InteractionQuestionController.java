package com.tianji.learning.controller;


import com.tianji.common.domain.dto.PageDTO;
import com.tianji.learning.domain.dto.QuestionFormDTO;
import com.tianji.learning.domain.query.QuestionPageQuery;
import com.tianji.learning.domain.vo.QuestionVO;
import com.tianji.learning.service.IInteractionQuestionService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;

/**
 * <p>
 * 互动提问的问题表 前端控制器
 * </p>
 *
 * @author auth
 * @since 2026-05-13
 */
@Api(tags = "问题互动相关的接口")
@RestController
@RequestMapping("/questions")
@RequiredArgsConstructor
public class InteractionQuestionController {

    private final IInteractionQuestionService InteractionQuestionService;

    @ApiOperation("新增问题")
    @PostMapping
    public void AddInteractionQuestion(@Valid @RequestBody QuestionFormDTO questionFormDTO){
        InteractionQuestionService.addInteractionQuestion(questionFormDTO);
    }

    @ApiOperation("修改问题")
    @PutMapping("/{id}")
    public void UpdateInteractionQuestion(@PathVariable("id") Long id, @Valid @RequestBody QuestionFormDTO questionFormDTO){
        InteractionQuestionService.updateInteractionQuestion(id,questionFormDTO);
    }

    @ApiOperation("删除我的问题")
    @DeleteMapping ("/{id}")
    public void InteractionQuestionDelete(@PathVariable("id") long id){
        InteractionQuestionService.InteractionQuestionDelete(id);
    }

    @ApiOperation("分页查询问题")
    @GetMapping("/page")
    public PageDTO<QuestionVO> queryQuestionPage(QuestionPageQuery questionPageQuery){
        PageDTO<QuestionVO> pageDTO = InteractionQuestionService.queryQuestionPage(questionPageQuery);
        return pageDTO;
    }

    @ApiOperation("根据id查询问题详情信息")
    @GetMapping("/{id}")
    public QuestionVO queryQuestionById(@PathVariable("id") Long id){
        return  InteractionQuestionService.queryQuestionById(id);
    }

}

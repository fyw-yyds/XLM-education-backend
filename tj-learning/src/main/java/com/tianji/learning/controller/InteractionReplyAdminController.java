package com.tianji.learning.controller;


import com.tianji.common.domain.dto.PageDTO;
import com.tianji.learning.domain.dto.ReplyDTO;
import com.tianji.learning.domain.query.ReplyPageQuery;
import com.tianji.learning.domain.vo.ReplyVO;
import com.tianji.learning.service.IInteractionReplyService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * <p>
 * 互动问题的回答或评论 前端控制器
 * </p>
 *
 * @author auth
 * @since 2026-05-13
 */
@RestController
@Api(tags = "管理端互动问题的回答或评论")
@RequestMapping("/admin/replies")
@RequiredArgsConstructor
public class InteractionReplyAdminController {

    private final IInteractionReplyService interactionReplyService;

    @ApiOperation("分页查询回答和评论")
    @GetMapping("/page")
    public PageDTO<ReplyVO> queryPageReply(ReplyPageQuery page){
        return interactionReplyService.adminQueryPageReply(page);
    }

    @ApiOperation("显示或隐藏评论")
    @PutMapping("{id}/hidden/{hidden}")
    public void UpdateHidden(@PathVariable("id") Long id, @PathVariable("hidden") Boolean hidden){
        interactionReplyService.UpdateHidden(id,hidden);
    }

}

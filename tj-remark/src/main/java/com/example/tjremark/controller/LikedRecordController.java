package com.example.tjremark.controller;


import com.example.tjremark.domain.dto.LikeRecordFormDTO;
import com.example.tjremark.service.ILikedRecordService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.lang.reflect.Array;
import java.util.List;
import java.util.Set;

/**
 * <p>
 * 点赞记录表 前端控制器
 * </p>
 *
 * @author auth
 * @since 2026-05-17
 */
@RestController
@RequestMapping("/likes")
@RequiredArgsConstructor
@Api(tags = "点赞业务相关接口")
public class LikedRecordController {
    private final ILikedRecordService likedRecordService;

    @PostMapping
    @ApiOperation("添加点赞")
    public void addLikesRecord(@Valid @RequestBody LikeRecordFormDTO likeRecordDTO){
        likedRecordService.addLikesRecord(likeRecordDTO);
    }

    @GetMapping("/list")
    @ApiOperation("批量查询点赞点赞")
    public Set<Long> isBizLiked(@RequestParam("bizIds")List<Long> bizIds){
        return likedRecordService.isBizLiked(bizIds);
    }

}

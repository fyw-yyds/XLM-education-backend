package com.example.tjremark.service;

import com.example.tjremark.domain.dto.LikeRecordFormDTO;
import com.example.tjremark.domain.po.LikedRecord;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;
import java.util.Set;

/**
 * <p>
 * 点赞记录表 服务类
 * </p>
 *
 * @author auth
 * @since 2026-05-17
 */
public interface ILikedRecordService extends IService<LikedRecord> {

    void addLikesRecord(LikeRecordFormDTO likeRecordDTO);

    Set<Long> isBizLiked(List<Long> bizIds);

    void readLikedTimesAndSendMessage(String bizType, int maxBizSize);
}

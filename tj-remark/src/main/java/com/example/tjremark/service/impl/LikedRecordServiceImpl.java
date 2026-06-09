package com.example.tjremark.service.impl;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.segments.MergeSegments;
import com.example.tjremark.domain.dto.LikeRecordFormDTO;
import com.example.tjremark.domain.po.LikedRecord;
import com.example.tjremark.mapper.LikedRecordMapper;
import com.example.tjremark.service.ILikedRecordService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.tianji.api.dto.remark.LikedTimesDTO;
import com.tianji.common.autoconfigure.mq.RabbitMqHelper;
import com.tianji.common.constants.MqConstants;
import com.tianji.common.utils.BeanUtils;
import com.tianji.common.utils.StringUtils;
import com.tianji.common.utils.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static com.tianji.common.constants.MqConstants.Exchange.LIKE_RECORD_EXCHANGE;
import static com.tianji.common.constants.MqConstants.Key.LIKED_TIMES_KEY_TEMPLATE;

/**
 * <p>
 * 点赞记录表 服务实现类
 * </p>
 *
 * @author auth
 * @since 2026-05-17
 */
//@Service
@RequiredArgsConstructor
public class LikedRecordServiceImpl extends ServiceImpl<LikedRecordMapper, LikedRecord> implements ILikedRecordService {

    private final RabbitMqHelper rabbitMqHelper;

    @Override
    public void addLikesRecord(LikeRecordFormDTO likeRecordDTO) {
        //1 根据前端返回的参数，判断是点赞还是取消点赞
        Boolean suc  = likeRecordDTO.getLiked() ? like(likeRecordDTO) : unLike(likeRecordDTO);

        //2 添加或删除（取消）点赞失败，直接结束
        if (suc.equals(false)){
            return;
        }

        //3 统计点赞数
        Long count = lambdaQuery()
                .eq(LikedRecord::getBizType, likeRecordDTO.getBizType())
                .count();
        int Likes = count.intValue();

        //4 发送mq通知
        rabbitMqHelper.send(
                LIKE_RECORD_EXCHANGE,
                StringUtils.format(LIKED_TIMES_KEY_TEMPLATE,likeRecordDTO.getBizType()),
                LikedTimesDTO.of(likeRecordDTO.getBizId(),Likes)
        );

    }

    @Override
    public Set<Long> isBizLiked(List<Long> bizIds) {
        Long userId = UserContext.getUser();
        List<LikedRecord> list = lambdaQuery()
                .in(LikedRecord::getBizId, bizIds)
                .eq(LikedRecord::getUserId, userId)
                .list();
        return list.stream().map(LikedRecord::getBizId).collect(Collectors.toSet());

    }

    @Override
    public void readLikedTimesAndSendMessage(String bizType, int maxBizSize) {

    }

    private Boolean unLike(LikeRecordFormDTO likeRecordDTO) {
        Long userId = UserContext.getUser();
        return remove(new QueryWrapper<LikedRecord>().lambda()
                .eq(LikedRecord::getBizId, likeRecordDTO.getBizId())
                .eq(LikedRecord::getUserId, userId));
    }

    private Boolean like(LikeRecordFormDTO likeRecordDTO) {
        Long userId = UserContext.getUser();
        //1 查询记录是否存在
        Long count = lambdaQuery()
                .eq(LikedRecord::getBizId, likeRecordDTO.getBizId())
                .eq(LikedRecord::getUserId, userId)
                .count();

        //2 存在直接结束
        if (count > 0){
            return false;
        }

        //3 不存在，添加点赞记录
        LikedRecord likedRecord = BeanUtils.copyBean(likeRecordDTO, LikedRecord.class);
        likedRecord.setUserId(userId);
        likedRecord.setCreateTime(LocalDateTime.now());
        likedRecord.setUpdateTime(LocalDateTime.now());
        save(likedRecord);
        return true;

    }
}

package com.example.tjremark.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.example.tjremark.Constants.redisConstants;
import com.example.tjremark.domain.dto.LikeRecordFormDTO;
import com.example.tjremark.domain.po.LikedRecord;
import com.example.tjremark.mapper.LikedRecordMapper;
import com.example.tjremark.service.ILikedRecordService;
import com.tianji.api.dto.remark.LikedTimesDTO;
import com.tianji.common.autoconfigure.mq.RabbitMqHelper;
import com.tianji.common.utils.BeanUtils;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.StringUtils;
import com.tianji.common.utils.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.StringRedisConnection;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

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
@Service
@RequiredArgsConstructor
public class LikedRecordRedisServiceImpl extends ServiceImpl<LikedRecordMapper, LikedRecord> implements ILikedRecordService, redisConstants {

    private final RabbitMqHelper rabbitMqHelper;

    private final StringRedisTemplate redisTemplate;



    @Override
    public void addLikesRecord(LikeRecordFormDTO likeRecordDTO) {
        //1 根据前端返回的参数，判断是点赞还是取消点赞
        Boolean suc  = likeRecordDTO.getLiked() ? like(likeRecordDTO) : unLike(likeRecordDTO);

        //2 添加或删除（取消）点赞失败，直接结束
        if (suc.equals(false)){
            return;
        }

        //3 统计点赞数
        String key = redisConstants.LIKES_BIZ_KEY_PREFIX + likeRecordDTO.getBizId();
        Long likesTimes = redisTemplate.opsForSet().size(key);
        if (likesTimes == null){
            return;
        }

        //4 添加缓存
        redisTemplate.opsForZSet().add(
                redisConstants.LIKES_TIMES_KEY_PREFIX + likeRecordDTO.getBizType(),
                likeRecordDTO.getBizId().toString(),
                likesTimes
        );

    }

    @Override
    public Set<Long> isBizLiked(List<Long> bizIds) {
        Long userId = UserContext.getUser();
        // 使用redisTemplate的Pipelined进行批处理（减少网路传输，提高性能）
        List<Object> objects = redisTemplate.executePipelined((RedisCallback<Object>) connection -> {
            StringRedisConnection stringConnection = (StringRedisConnection) connection;
            // 遍历bizIds判断用户是否在对应的bizId点过赞 点过返回true，反则返回false
            for (Long bizId : bizIds) {
                String key = redisConstants.LIKES_BIZ_KEY_PREFIX + bizId;
                stringConnection.sIsMember(key, userId.toString());
            }
            return null;
        });
        // 获取当前用户点赞过的业务id
        // 方法一for循环
        Set<Long> set = new HashSet<>();
        for (int i = 0; i < objects.size(); i++) {
            Boolean o = (Boolean) objects.get(i);
            if (o){
                Long bizId = bizIds.get(i);
                set.add(bizId);
            }
        }
        // 方法二stream流
        Set<Long> collect = IntStream.range(0, objects.size()).filter(i -> (boolean) objects.get(i))
                .mapToObj(bizIds::get)
                .collect(Collectors.toSet());

        return collect;

    }

    @Override
    public void readLikedTimesAndSendMessage(String bizType, int maxBizSize) {
        //1 读取并移出redis中缓存的点赞数量
        Set<ZSetOperations.TypedTuple<String>> Tuples =
                redisTemplate.opsForZSet().popMin(redisConstants.LIKES_TIMES_KEY_PREFIX + bizType, maxBizSize);

        //2 数据转换
        if (CollUtils.isEmpty(Tuples)) {
            return;
        }
        List<LikedTimesDTO> list = new ArrayList<>(Tuples.size());
        for (ZSetOperations.TypedTuple<String> tuple : Tuples) {
            String bizId = tuple.getValue();
            Double likedTimes = tuple.getScore();
            if (bizId == null || likedTimes == null) {
                continue;
            }
            list.add(LikedTimesDTO.of(Long.valueOf(bizId), likedTimes.intValue()));
        }

        //3 发送mq通知
        rabbitMqHelper.send(
                LIKE_RECORD_EXCHANGE,
                StringUtils.format(LIKED_TIMES_KEY_TEMPLATE,bizType),
                list
        );

    }

    private Boolean unLike(LikeRecordFormDTO likeRecordDTO) {
        // 获取登录用户
        Long userId = UserContext.getUser();
        // 删除缓存
        String key = redisConstants.LIKES_BIZ_KEY_PREFIX + likeRecordDTO.getBizId();
        Long result = redisTemplate.opsForSet().remove(key, userId.toString());
        return result != null && result > 0;
    }

    private Boolean like(LikeRecordFormDTO likeRecordDTO) {
        // 获取登录用户
        Long userId = UserContext.getUser();
        // 新增缓存
        String key = redisConstants.LIKES_BIZ_KEY_PREFIX + likeRecordDTO.getBizId();
        Long result = redisTemplate.opsForSet().add(key, userId.toString());

        return result != null && result > 0;

    }
}

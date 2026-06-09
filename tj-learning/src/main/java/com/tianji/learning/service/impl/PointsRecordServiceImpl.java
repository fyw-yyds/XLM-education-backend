package com.tianji.learning.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.tianji.common.domain.R;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.DateUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.learning.Constans.SignRecordConstants;
import com.tianji.learning.domain.po.PointsRecord;
import com.tianji.learning.domain.vo.PointsStatisticsVO;
import com.tianji.learning.enums.PointsRecordType;
import com.tianji.learning.mapper.PointsRecordMapper;
import com.tianji.learning.service.IPointsRecordService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * <p>
 * 学习积分记录，每个月底清零 服务实现类
 * </p>
 *
 * @author auth
 * @since 2026-05-20
 */
@Service
@RequiredArgsConstructor
public class PointsRecordServiceImpl extends ServiceImpl<PointsRecordMapper, PointsRecord> implements IPointsRecordService {

    private final StringRedisTemplate redisTemplate;

    @Override
    public void addPointsRecords(Long userId, Integer points, PointsRecordType pointsRecordType) {
        //当前要添加积分类型的最大积分上限
        int maxPoints = pointsRecordType.getMaxPoints();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime endTime = DateUtils.getDayEndTime(now);
        LocalDateTime startTime = DateUtils.getDayStartTime(now);
        int realPoints = points;
        // 1 查询当前要添加积分的类型是否有上限
        if (maxPoints > 0){
            //2 有，查询当日已得积分
            Integer currentPoints = queryUserPointsByTypeAndDate(userId,pointsRecordType,endTime,startTime);

            //3 查看是否已超出积分上线
            if (currentPoints >= maxPoints){
                return;
            }

            //4 判断当日已得积分加现在添加的积分是否超出积分上线。
            if (currentPoints + points >= maxPoints){
                realPoints = maxPoints - currentPoints;
            }
        }

        //5 保存积分记录
        PointsRecord pr = new PointsRecord();
        pr.setUserId(userId);
        pr.setPoints(realPoints);
        pr.setType(pointsRecordType);
        save(pr);

        //6 添加积分到redis
        String key = SignRecordConstants.POINTS_BOARDS_KEY_PREFIX + now.format(DateUtils.POINTS_BOARD_SUFFIX_FORMATTER);
        redisTemplate.opsForZSet().incrementScore(key,userId.toString(),realPoints);
    }

    @Override
    public List<PointsStatisticsVO> queryMyPointsToday() {
        //1 获取用户信息和当前时间
        Long userId = UserContext.getUser();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime beginTime = DateUtils.getDayStartTime(now);
        LocalDateTime endTime = DateUtils.getDayEndTime(now);

        //2 查询用户当天获取的积分
        QueryWrapper<PointsRecord> wrapper = new QueryWrapper<>();
        wrapper.lambda()
                .eq(PointsRecord::getUserId,userId)
                .between(PointsRecord::getCreateTime,beginTime,endTime);
        List<PointsRecord> recordList = getBaseMapper().queryUserPointsByDate(wrapper);
        if (CollUtils.isEmpty(recordList)){
            return CollUtils.emptyList();
        }

        //3 封装返回
        List<PointsStatisticsVO> voList = new ArrayList<>(recordList.size());
        for (PointsRecord record : recordList) {
            PointsStatisticsVO vo = new PointsStatisticsVO();
            vo.setMaxPoints(record.getType().getMaxPoints());
            vo.setType(record.getType().getDesc());
            vo.setPoints(record.getPoints());
            voList.add(vo);
        }

        return voList;
    }

    private Integer queryUserPointsByTypeAndDate(Long userId, PointsRecordType type, LocalDateTime endTime, LocalDateTime startTime) {
        QueryWrapper<PointsRecord> wrapper = new QueryWrapper<>();
        wrapper.lambda()
                .eq(PointsRecord::getUserId,userId)
                .eq(type != null,PointsRecord::getType,type)
                .between(endTime != null && startTime != null,
                        PointsRecord::getCreateTime,startTime,endTime);
        Integer points = getBaseMapper().queryUserPointsByTypeAndDate(wrapper);

        return points == null ? 0 : points ;
    }
}

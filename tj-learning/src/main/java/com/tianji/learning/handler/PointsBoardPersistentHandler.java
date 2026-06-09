package com.tianji.learning.handler;

import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.DateUtils;
import com.tianji.learning.Constans.SignRecordConstants;
import com.tianji.learning.domain.po.PointsBoard;
import com.tianji.learning.service.IPointsBoardSeasonService;
import com.tianji.learning.service.IPointsBoardService;
import com.tianji.learning.utils.TableInfoContext;
import com.xxl.job.core.context.XxlJobHelper;
import com.xxl.job.core.handler.annotation.XxlJob;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.mapping.RedisMappingContext;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Component
@RequiredArgsConstructor
public class PointsBoardPersistentHandler {


    private final IPointsBoardSeasonService seasonService;

    private final IPointsBoardService pointsBoardService;

    private final StringRedisTemplate redisTemplate;


    @XxlJob("createTableJob")
    public void createPointsBoardTableBySeason(){
        // 1.获取上月时间
        LocalDateTime time = LocalDateTime.now().minusMonths(1);
        // 2.查询赛季id
        Integer season = seasonService.querySeasonByTime(time);
        if (season == null) {
            // 赛季不存在
            return;
        }
        // 3.创建表
        pointsBoardService.createPointsBoardTableBySeason(season);
    }

    @XxlJob("savePointsBoard2DB")
    public void savePointsBoard2DB(){
        // 1.获取上月时间
        LocalDateTime time = LocalDateTime.now().minusMonths(1);

        // 2.计算赛季表名并存入treadLocal
        Integer season = seasonService.querySeasonByTime(time);
        TableInfoContext.setInfo("points_board_" + season);

        // 3.拼接key
        String key = SignRecordConstants.POINTS_BOARDS_KEY_PREFIX +
        time.format(DateUtils.POINTS_BOARD_SUFFIX_FORMATTER);

        // 4.分页查询数据
        // (任务分片）
        // 获取当前实例的编号
        int index = XxlJobHelper.getShardIndex();
        // 获取下一页的跨度
        int total = XxlJobHelper.getShardTotal();
        int pageNo = index + 1;  // 起始页，就是分片序号+1
        int pageSize = 1000;
        while(true) {
            List<PointsBoard> pointsBoards = pointsBoardService.queryMyCurrenBoardList(key, pageNo, pageSize);
            if (CollUtils.isEmpty(pointsBoards)){
                break;
            }
            // 将PointsBoard的排名覆盖到id
            pointsBoards.forEach(b ->{
                b.setId(b.getRank().longValue());
                b.setRank(null);
            } );
            // 5.持久化到数据库
            pointsBoardService.saveBatch(pointsBoards);
            // 翻页
            pageNo += total;
        }
        TableInfoContext.remove();
    }

    @XxlJob("clearPointsBoardFromRedis")
    public void clearPointsBoardFromRedis(){
        // 1.获取上月时间
        LocalDateTime time = LocalDateTime.now().minusMonths(1);

        // 2.拼接key
        String key = SignRecordConstants.POINTS_BOARDS_KEY_PREFIX +
                time.format(DateUtils.POINTS_BOARD_SUFFIX_FORMATTER);

        // 3.清除redis中的数据
        redisTemplate.unlink(key);
    }
}

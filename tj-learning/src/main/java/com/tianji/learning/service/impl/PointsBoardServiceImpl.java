package com.tianji.learning.service.impl;

import com.tianji.api.client.user.UserClient;
import com.tianji.api.dto.user.UserDTO;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.DateUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.learning.Constans.SignRecordConstants;
import com.tianji.learning.domain.po.PointsBoard;
import com.tianji.learning.domain.query.PointsBoardQuery;
import com.tianji.learning.domain.vo.PointsBoardItemVO;
import com.tianji.learning.domain.vo.PointsBoardVO;
import com.tianji.learning.mapper.PointsBoardMapper;
import com.tianji.learning.service.IPointsBoardService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.BoundZSetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * <p>
 * 学霸天梯榜 服务实现类
 * </p>
 *
 * @author auth
 * @since 2026-05-20
 */
@Service
@RequiredArgsConstructor
public class PointsBoardServiceImpl extends ServiceImpl<PointsBoardMapper, PointsBoard> implements IPointsBoardService {

    private static final String POINTS_BOARD_TABLE_PREFIX = "points_board_";
    private final StringRedisTemplate redisTemplate;
    private final UserClient userClient;

    @Override
    public PointsBoardVO queryPointsBoardBySeason(PointsBoardQuery query) {
        Long season = query.getSeason();
        LocalDateTime now = LocalDateTime.now();
        String key = SignRecordConstants.POINTS_BOARDS_KEY_PREFIX + now.format(DateUtils.POINTS_BOARD_SUFFIX_FORMATTER);
        boolean isCurrent = season == null || season == 0;
        //1 查询我的积分排名
        PointsBoard MyBoard = isCurrent
                ? queryMyCurrenBoard(key)     // 查询实时的积分排名（redis）
                : queryMyHistoryBoard(season); // 查询历史的积分排名 （Mysql）

        //2 查询排名列表
        List<PointsBoard> list = isCurrent 
                ? queryMyCurrenBoardList(key,query.getPageNo(),query.getPageSize())   // 查询实时的排名列表（redis）
                : queryMyHistoryBoardList(query);  // 查询历史的排名列表（Mysql）
        
        //3 封装vo
        PointsBoardVO vo = new PointsBoardVO();
        //3.1 封装我的积分排名
        if (MyBoard != null){
            vo.setPoints(MyBoard.getPoints());
            vo.setRank(MyBoard.getRank());
        }


        // 3.2 获取用户姓名
        if (CollUtils.isEmpty(list)){
            return vo;
        }
        Set<Long> uIds = list.stream().map(PointsBoard::getUserId).collect(Collectors.toSet());
        List<UserDTO> userDTOS = userClient.queryUserByIds(uIds);
        Map<Long, String> userMap = new HashMap<>(userDTOS.size());
        if (CollUtils.isNotEmpty(userDTOS)){
            userMap = userDTOS.stream().collect(Collectors.toMap(
                    UserDTO::getId, UserDTO::getUsername
            ));
        }

        //3.3 封装排名列表
        List<PointsBoardItemVO> voList = new ArrayList<>(list.size());
        for (PointsBoard p : list) {
            PointsBoardItemVO pbv = new PointsBoardItemVO();
            pbv.setPoints(p.getPoints());
            pbv.setRank(p.getRank());
            pbv.setName(userMap.get(p.getUserId()));
            voList.add(pbv);
        }
        vo.setBoardList(voList);

        return vo;
    }

    @Override
    public void createPointsBoardTableBySeason(Integer season) {
        getBaseMapper().createPointsBoardTable(POINTS_BOARD_TABLE_PREFIX + season);
    }

    private List<PointsBoard> queryMyHistoryBoardList(PointsBoardQuery query) {
        return null;

    }

    @Override
    public List<PointsBoard> queryMyCurrenBoardList(String key, Integer pageNo, Integer pageSize) {
        // 计算分页
        int from = (pageNo - 1) * pageSize;
        Set<ZSetOperations.TypedTuple<String>> tuples = redisTemplate.opsForZSet()
                .reverseRangeWithScores(key, from, from + pageSize + 1);
        if (CollUtils.isEmpty(tuples)){
            return CollUtils.emptyList();
        }
        List<PointsBoard> list = new ArrayList<>(tuples.size());
        int rank = from + 1;
        for (ZSetOperations.TypedTuple<String> tuple : tuples) {
            if (tuple.getValue() == null || tuple.getScore() == null){
                continue;
            }
            PointsBoard p = new PointsBoard();
            p.setUserId(Long.valueOf(tuple.getValue()));
            p.setPoints(tuple.getScore().intValue());
            p.setRank(rank++);
            list.add(p);
        }

        return list;
    }

    private PointsBoard queryMyHistoryBoard(Long season) {
        return null;

    }

    private PointsBoard queryMyCurrenBoard(String key) {
        // 获取指定key的ops
        BoundZSetOperations<String, String> ops = redisTemplate.boundZSetOps(key);
        // 获取当前登录用户
        String userId = UserContext.getUser().toString();

        // 查询得分
        Double score = ops.score(userId);
        // 查询排名
        Long rank = ops.reverseRank(userId);

        PointsBoard p = new PointsBoard();
        p.setRank(rank == null ? 0 : rank.intValue() + 1);
        p.setPoints(score == null ? 0 : score.intValue());

        return p;
    }
}

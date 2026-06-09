package com.tianji.learning.service.impl;

import com.tianji.common.autoconfigure.mq.RabbitMqHelper;
import com.tianji.common.constants.MqConstants;
import com.tianji.common.exceptions.BizIllegalException;
import com.tianji.common.utils.BooleanUtils;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.DateUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.learning.Constans.SignRecordConstants;
import com.tianji.learning.domain.vo.SignResultVO;
import com.tianji.learning.enums.PointsRecordType;
import com.tianji.learning.mq.SignInMessage;
import com.tianji.learning.service.ISignRecordService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.connection.BitFieldSubCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SignRecordServiceImpl implements ISignRecordService {

    private final StringRedisTemplate redisTemplate;
    private final RabbitMqHelper rabbitMqHelper;
    @Override
    public SignResultVO addSignRecord() {
        //1 签到
        //1.1 拼接key
        Long userId = UserContext.getUser();
        LocalDate now = LocalDate.now();
        String key = SignRecordConstants.SIGN_RECORD_KEY_PREFIX
                + userId + now.format(DateUtils.SIGN_DATE_SUFFIX_FORMATTER);

        //1.2 获取偏移量（当前天数-1）
        int offset = now.getDayOfMonth() - 1;

        //1.2 签到（重复签到会返回true）
        Boolean exits = redisTemplate.opsForValue().setBit(key, offset, true);
        // 判断是否为重复签到
        if (BooleanUtils.isTrue(exits)){
            throw new BizIllegalException("不允许重复签到");
        }
        //2 获取连续签到次数
        int signDays = SignDays(key,now.getDayOfMonth());

        //3 计算签到积分
        int rewardPoints = 0;
        switch (signDays){
            case 7:
                rewardPoints = 10;
                break;
            case 14:
                rewardPoints = 20;
                break;
            case 28:
                rewardPoints = 40;
                break;
        }

        //4 保存积分明细
        rabbitMqHelper.send(
                MqConstants.Exchange.LEARNING_EXCHANGE,
                MqConstants.Key.SIGN_IN,
                SignInMessage.of(userId,rewardPoints + 1)
        );

        //5 封装返回
        SignResultVO vo = new SignResultVO();
        vo.setSignDays(signDays);
        vo.setSignPoints(rewardPoints);
        return vo;
    }

    @Override
    public Integer[] querySignRecord() {
        Long userId = UserContext.getUser();
        LocalDate now = LocalDate.now();
        String key = SignRecordConstants.SIGN_RECORD_KEY_PREFIX
                + userId + now.format(DateUtils.SIGN_DATE_SUFFIX_FORMATTER);

        List<Long> list = redisTemplate.opsForValue().bitField(key,
                BitFieldSubCommands.create().get(
                        BitFieldSubCommands.BitFieldType.unsigned(now.getDayOfMonth())).valueAt(0));
        if (CollUtils.isEmpty(list)){
            return new Integer[0];
        }
        int num = list.get(0).intValue();
        int size = now.getDayOfMonth();
        Integer[] arr = new Integer[size];
        for (int i = 1; i <= size; i++) {
            arr[size - i] = (num & 1);
            num >>>= 1;
        }
        return arr;
    }

    private int SignDays(String key, int len) {
        //1 获取本月第一天到今天的所有签到信息
        List<Long> list = redisTemplate.opsForValue().bitField(key,
                BitFieldSubCommands.create().get(
                        BitFieldSubCommands.BitFieldType.unsigned(len)).valueAt(0));
        if (CollUtils.isEmpty(list)){
            return 0;
        }
        int num = list.get(0).intValue();

        //2 循环签到信息与1做&运算，直到false终止
        int count = 0;
        while ((num & 1) == 1){
            //3 如果为true表示当天签到了，计数器+1
            count++;
            //4 签到消息右移，获取上一天的签到信息
            num >>>= 1;     // 无符号右移且赋值给原来的值
        }
        return count;
    }
}

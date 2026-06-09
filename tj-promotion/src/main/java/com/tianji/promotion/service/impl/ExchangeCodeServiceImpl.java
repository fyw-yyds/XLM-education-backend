package com.tianji.promotion.service.impl;

import com.tianji.promotion.domain.po.Coupon;
import com.tianji.promotion.domain.po.ExchangeCode;
import com.tianji.promotion.mapper.ExchangeCodeMapper;
import com.tianji.promotion.service.IExchangeCodeService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.tianji.promotion.utils.CodeUtil;
import org.springframework.data.redis.core.BoundValueOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

import static com.tianji.promotion.constans.promotionConstants.*;

/**
 * <p>
 * 兑换码 服务实现类
 * </p>
 *
 * @author auth
 * @since 2026-05-25
 */
@Service
public class ExchangeCodeServiceImpl extends ServiceImpl<ExchangeCodeMapper, ExchangeCode> implements IExchangeCodeService {

    private final BoundValueOperations<String, String> bvot;
    private final StringRedisTemplate redisTemplate;

    public ExchangeCodeServiceImpl(StringRedisTemplate redisTemplate){
        this.redisTemplate = redisTemplate;
        this.bvot = redisTemplate.boundValueOps(COUPON_CODE_SERIAL_KEY);
    }

    @Override
    @Async("GenerateExchangeCodeExecutor")
    public void aysncGenerateCode(Coupon cou) {
        //1 获取发放数量
        Integer totalNum = cou.getTotalNum();

        //2 获取redis最大自增序列号
        Long result = bvot.increment(totalNum);
        if (result == null){
            return;
        }
        int MaxSerialNum = result.intValue();


        List<ExchangeCode> list = new ArrayList<>();
        //3 循环生成代码
        for (int serialNum = MaxSerialNum - totalNum + 1; serialNum <= MaxSerialNum; serialNum++){
            String code = CodeUtil.generateCode(serialNum, cou.getId());
            ExchangeCode e = new ExchangeCode();
            e.setCode(code);
            e.setId(serialNum);
            e.setExchangeTargetId(cou.getId());
            e.setExpiredTime(cou.getIssueEndTime());
            list.add(e);
        }

        //4 保存数据库
        saveBatch(list);

        //5 添加最大序列化到缓存
        redisTemplate.opsForZSet().add(COUPON_RANGE_KEY,cou.getId().toString(),MaxSerialNum);
    }

    @Override
    public Boolean updateExchangeMapMark(long serialNum, boolean b) {
        return redisTemplate.opsForValue().setBit(COUPON_CODE_MAP_KEY, serialNum, b);
    }

}

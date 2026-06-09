package com.tianji.promotion.service.impl;

import cn.hutool.core.bean.copier.CopyOptions;
import com.tianji.common.autoconfigure.mq.RabbitMqHelper;
import com.tianji.common.autoconfigure.redisson.annotations.Lock;
import com.tianji.common.exceptions.BadRequestException;
import com.tianji.common.exceptions.BizIllegalException;
import com.tianji.common.exceptions.DbException;
import com.tianji.common.utils.BeanUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.promotion.domain.dto.UserCouponDTO;
import com.tianji.promotion.domain.po.Coupon;
import com.tianji.promotion.domain.po.ExchangeCode;
import com.tianji.promotion.domain.po.UserCoupon;
import com.tianji.promotion.enums.ExchangeCodeStatus;
import com.tianji.promotion.mapper.CouponMapper;
import com.tianji.promotion.mapper.UserCouponMapper;
import com.tianji.promotion.service.IExchangeCodeService;
import com.tianji.promotion.service.IUserCouponService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.tianji.promotion.utils.CodeUtil;
import com.tianji.promotion.utils.MyLock;
import com.tianji.promotion.utils.redisLock;
import lombok.RequiredArgsConstructor;
import lombok.Synchronized;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.aop.framework.AopContext;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static com.tianji.common.constants.MqConstants.Exchange.PROMOTION_EXCHANGE;
import static com.tianji.common.constants.MqConstants.Key.COUPON_RECEIVE;
import static com.tianji.promotion.constans.promotionConstants.*;

/**
 * <p>
 * 用户领取优惠券的记录，是真正使用的优惠券信息 服务实现类
 * </p>
 *
 * @author auth
 * @since 2026-05-26
 */

@Service
@RequiredArgsConstructor
public class UserCouponServiceImpl extends ServiceImpl<UserCouponMapper, UserCoupon> implements IUserCouponService {

    private final CouponMapper couponMapper;
    private final IExchangeCodeService exchangeCodeService;
    private final StringRedisTemplate redisTemplate;
    private final RabbitMqHelper mqHelper;
    @Override
    @Lock(name = "lock:coupon:#{couponId}")
    public void saveUserCoupon(Long couponId) {
        //1 查询优惠卷是否存在
        Coupon coupon = queryCouponByCache(couponId);
        if (coupon == null) {
            throw new BadRequestException("优惠卷不存在");
        }

        //2 判断是否在有效期内
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(coupon.getIssueBeginTime()) || now.isAfter(coupon.getIssueEndTime())){
            throw new BadRequestException("优惠卷不在有效期内");
        }

        //3 判断库存是否充足
        if (coupon.getTotalNum() <= 0){
            throw new BadRequestException("库存不足");
        }
        Long userId = UserContext.getUser();

        //4 判断用户领取的卷是否超过上限
        Long count =  redisTemplate.opsForHash().increment(USER_COUPON_CACHE_KEY_PREFIX, userId.toString(),1);
        if (count > coupon.getUserLimit()){
            throw new BadRequestException("超出限领数量");
        }

        //5 扣减缓存中的优惠卷数量
        redisTemplate.opsForHash().increment(COUPON_CACHE_KEY_PREFIX + couponId,"TotalNum",-1);

        //6 发送异步通知
        UserCouponDTO uc = new UserCouponDTO();
        uc.setUserId(userId);
        uc.setCouponId(couponId);
        mqHelper.send(PROMOTION_EXCHANGE,COUPON_RECEIVE,uc);

        /*UserCouponServiceImpl userCouponService = (UserCouponServiceImpl) AopContext.currentProxy();
        userCouponService.checkAadCreateUserCoupon(coupon, userId);*/
    }

    private Coupon queryCouponByCache(Long couponId) {

        Map<Object, Object> map = redisTemplate.opsForHash().entries(COUPON_CACHE_KEY_PREFIX + couponId);
        if (map.isEmpty()){
            return null;
        }
        return BeanUtils.mapToBean(map, Coupon.class,false,CopyOptions.create());
    }

    @Override
    @Lock(name = "lock:coupon:#{T(com.tianji.common.utils.UserContext).getUser()}")
    public void exchangeCoupon(String code) {
        //1 解析兑换码
        long serialNum = CodeUtil.parseCode(code);

        //2 是否已兑换
        Boolean isUse = exchangeCodeService.updateExchangeMapMark(serialNum,true);
        if (isUse){
            throw new BizIllegalException("兑换码已失效");
        }
        try {
            //3 查询兑换码
            Set<String> set = redisTemplate.opsForZSet().rangeByScore(COUPON_RANGE_KEY, serialNum, 5008, 0, 1);
            if (set.isEmpty()){
                throw new BizIllegalException("兑换码不存在");
            }
            String string = set.iterator().next();
            Long couponId = Long.valueOf(string);
            Coupon coupon = queryCouponByCache(couponId);
            if (coupon == null){
                throw new BizIllegalException("优惠卷不存在");
            }

            //4 是否过期
            LocalDateTime now = LocalDateTime.now();
            if (now.isBefore(coupon.getIssueBeginTime()) || now.isAfter(coupon.getIssueEndTime())){
                throw new BizIllegalException("兑换码已过期");
            }

            //5 检擦是否超出限领数量
            Long userId = UserContext.getUser();
            String key = USER_COUPON_CACHE_KEY_PREFIX + couponId;
            Long userLimit = redisTemplate.opsForHash().increment(key, userId.toString(), 1);
            if (userLimit > coupon.getUserLimit()){
                throw new BizIllegalException("兑换超过上限");
            }

            //6 发送mq通知
            UserCouponDTO uc = new UserCouponDTO();
            uc.setCouponId(couponId);
            uc.setUserId(userId);
            uc.setSerialNum((int)serialNum);
            mqHelper.send(PROMOTION_EXCHANGE,COUPON_RECEIVE,uc);


        } catch (Exception e) {
            exchangeCodeService.updateExchangeMapMark(serialNum,true);
            throw e;
        }
    }

    @Transactional
    @Override
    public void checkAadCreateUserCoupon(UserCouponDTO uc){
        Coupon coupon = couponMapper.selectById(uc.getCouponId());

        //5 减少优惠卷库存
        int i = couponMapper.inIssuenum(coupon.getId());
        if (i == 0){
            throw new DbException("库存不足");
        }

        //6 新增优惠卷
        saveUserCoupon(coupon,uc.getUserId());

        //7 更新兑换码状态
        if (uc.getSerialNum() != null) {
            exchangeCodeService.lambdaUpdate()
                    .set(ExchangeCode::getUserId, uc.getUserId())
                    .set(ExchangeCode::getStatus, ExchangeCodeStatus.USED)
                    .eq(ExchangeCode::getId, uc.getSerialNum())
                    .update();
        }
    }

    private void saveUserCoupon(Coupon coupon, Long userId) {
        // 1.基本信息
        UserCoupon uc = new UserCoupon();
        uc.setUserId(userId);
        uc.setCouponId(coupon.getId());
        // 2.有效期信息
        LocalDateTime termBeginTime = coupon.getTermBeginTime();
        LocalDateTime termEndTime = coupon.getTermEndTime();
        if (termBeginTime == null) {
            termBeginTime = LocalDateTime.now();
            termEndTime = termBeginTime.plusDays(coupon.getTermDays());
        }
        uc.setTermBeginTime(termBeginTime);
        uc.setTermEndTime(termEndTime);
        // 3.保存
        save(uc);
    }
}

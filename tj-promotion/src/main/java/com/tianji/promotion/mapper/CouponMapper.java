package com.tianji.promotion.mapper;

import com.tianji.promotion.domain.po.Coupon;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Update;

/**
 * <p>
 * 优惠券的规则信息 Mapper 接口
 * </p>
 *
 * @author auth
 * @since 2026-05-25
 */
public interface CouponMapper extends BaseMapper<Coupon> {

    @Update("UPDATE tj_promotion.coupon SET issue_num = issue_num + 1 where id = #{couponId} AND issue_num < total_num")
    int inIssuenum(Long couponId);
}

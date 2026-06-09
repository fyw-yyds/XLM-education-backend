package com.tianji.promotion.service.impl;

import cn.hutool.core.io.unit.DataUnit;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tianji.common.domain.dto.PageDTO;
import com.tianji.common.exceptions.BadRequestException;
import com.tianji.common.exceptions.BizIllegalException;
import com.tianji.common.utils.*;
import com.tianji.promotion.domain.dto.CouponFormDTO;
import com.tianji.promotion.domain.dto.CouponIssueFormDTO;
import com.tianji.promotion.domain.po.Coupon;
import com.tianji.promotion.domain.po.CouponScope;
import com.tianji.promotion.domain.po.UserCoupon;
import com.tianji.promotion.domain.query.CouponQuery;
import com.tianji.promotion.domain.vo.CouponPageVO;
import com.tianji.promotion.domain.vo.CouponVO;
import com.tianji.promotion.enums.CouponStatus;
import com.tianji.promotion.enums.ObtainType;
import com.tianji.promotion.enums.UserCouponStatus;
import com.tianji.promotion.mapper.CouponMapper;
import com.tianji.promotion.service.ICouponScopeService;
import com.tianji.promotion.service.ICouponService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.tianji.promotion.service.IExchangeCodeService;
import com.tianji.promotion.service.IUserCouponService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.tianji.promotion.constans.promotionConstants.COUPON_CACHE_KEY_PREFIX;
import static com.tianji.promotion.constans.promotionConstants.USER_COUPON_CACHE_KEY_PREFIX;

/**
 * <p>
 * 优惠券的规则信息 服务实现类
 * </p>
 *
 * @author auth
 * @since 2026-05-25
 */
@Service
@RequiredArgsConstructor
public class CouponServiceImpl extends ServiceImpl<CouponMapper, Coupon> implements ICouponService {

    private final ICouponScopeService couponScopeService;
    private final IExchangeCodeService exchangeCodeService;
    private final IUserCouponService userCouponService;
    private final StringRedisTemplate redisTemplate;

    @Override
    @Transactional
    public void saveCoupon(CouponFormDTO dto) {
        //1 保存优惠卷
        Coupon coupon = BeanUtils.copyBean(dto, Coupon.class);
        save(coupon);

        if (!dto.getSpecific()){
            // 没有限定类型
            return;
        }
        //2 保存限定类型
        List<Long> scopes = dto.getScopes();
        Long couponId = coupon.getId();
        if (CollUtils.isEmpty(scopes)){
            throw new BadRequestException("获取数据错误");
        }
        List<CouponScope> list = scopes.stream()
                .map(bizId -> new CouponScope().setBizId(bizId).setCouponId(couponId))
                .collect(Collectors.toList());
        couponScopeService.saveBatch(list);
    }

    @Override
    public PageDTO<CouponPageVO> queryPageCoupon(CouponQuery query) {
        Integer type = query.getType();
        Integer status = query.getStatus();
        String name = query.getName();
        // 1.分页查询
        Page<Coupon> page = lambdaQuery()
                .eq(type != null, Coupon::getType, type)
                .eq(status != null, Coupon::getStatus, status)
                .like(StringUtils.isNotBlank(name), Coupon::getName, name)
                .page(query.toMpPageDefaultSortByCreateTimeDesc());
        List<Coupon> records = page.getRecords();
        if(CollUtils.isEmpty(records)){
            return PageDTO.empty(page);
        }

        // 2.封装vo
        List<CouponPageVO> list = BeanUtils.copyList(records, CouponPageVO.class);

        // 3.返回
        return PageDTO.of(page,list);
    }

    @Override
    public void beginIssue(CouponIssueFormDTO formDTO) {
        //1 查询优惠卷
        Coupon cou = getById(formDTO.getId());
        if (cou == null){
            throw new BadRequestException("查询不到优惠卷");
        }

        //2 判断当前状态是否为暂停或未发放
        if (cou.getStatus() != CouponStatus.PAUSE && cou.getStatus() != CouponStatus.DRAFT){
            throw new BizIllegalException("优惠券状态错误！");
        }

        //3 判断是否未立刻发放
        LocalDateTime now = LocalDateTime.now();
        Boolean isBegin = formDTO.getIssueBeginTime() == null || !now.isAfter(formDTO.getIssueBeginTime());
        Coupon c = BeanUtils.copyBean(formDTO, Coupon.class);
        if (isBegin){
            c.setStatus(CouponStatus.ISSUING);
            c.setIssueBeginTime(now);
        }else {
            c.setStatus(CouponStatus.UN_ISSUE);
        }

        //4 修改数据
        updateById(c);

        // 5 新增缓存
        if (isBegin){
            cou.setIssueBeginTime(c.getIssueBeginTime());
            cou.setIssueEndTime(c.getIssueEndTime());
            cacheCouponInfo(cou);
        }

        //6 判断是否需要生成兑换码. 优惠卷类型必须是兑换码，优惠卷状态必须是待发放
        if (cou.getObtainWay() == ObtainType.ISSUE && cou.getStatus() == CouponStatus.DRAFT){
            cou.setIssueEndTime(c.getIssueEndTime());
            exchangeCodeService.aysncGenerateCode(cou);
        }
    }

    private void cacheCouponInfo(Coupon cou) {
        HashMap<String,String> map = new HashMap<>(4);
        map.put("issueBeginTime", String.valueOf(DateUtils.toEpochMilli(cou.getIssueBeginTime())));
        map.put("issueEndTime", String.valueOf(DateUtils.toEpochMilli(cou.getIssueEndTime())));
        map.put("TotalNum",String.valueOf(cou.getTotalNum()));
        map.put("UserLimit",String.valueOf(cou.getUserLimit()));

        redisTemplate.opsForHash().putAll(COUPON_CACHE_KEY_PREFIX + cou.getId(), map);
    }

    @Override
    public List<CouponVO> queryIssueIngCoupon() {
        //1 查询优惠卷列表
        List<Coupon> coupons = lambdaQuery()
                .eq(Coupon::getStatus, CouponStatus.ISSUING)
                .eq(Coupon::getObtainWay, ObtainType.PUBLIC)
                .list();
        if (CollUtils.isEmpty(coupons)){
            return CollUtils.emptyList();
        }

        //2 查询用户优惠卷中该优惠卷的信息
        List<Long> couponIds = coupons.stream().map(Coupon::getId).collect(Collectors.toList());
        List<UserCoupon> userCoupons = userCouponService.lambdaQuery()
                .eq(UserCoupon::getUserId, UserContext.getUser())
                .in(UserCoupon::getCouponId, couponIds)
                .list();
        // 2.1 查询当前用户已获取的优惠卷数量
        Map<Long, Long> issuedMap = userCoupons.stream()
                .collect(Collectors.groupingBy(UserCoupon::getCouponId, Collectors.counting()));

        // 2.2 查询当前用户已获取的未使用的优惠卷数量
        Map<Long, Long> unuseMap = userCoupons.stream()
                .filter(uc -> uc.getStatus() == UserCouponStatus.UNUSED)
                .collect(Collectors.groupingBy(UserCoupon::getCouponId, Collectors.counting()));

        //3 封装vo
        List<CouponVO> list = new ArrayList<>(coupons.size());
        for (Coupon coupon : coupons) {
            CouponVO vo = BeanUtils.copyBean(coupon, CouponVO.class);
            //3.1 是否可以领取： 已经被领取的的优惠卷 < 优惠卷总数 && 当前用户获取的优惠卷数量 < 用户限领数量
            vo.setAvailable(coupon.getIssueNum() < coupon.getTotalNum() &&
                    issuedMap.getOrDefault(coupon.getId(),0L) < coupon.getUserLimit());

            //3.2 是否可以使用： 当前用户获取的未使用的优惠卷数量 > 0
            vo.setReceived(unuseMap.getOrDefault(coupon.getId(), 0L) > 0);
            list.add(vo);
        }

        return list;
    }
}

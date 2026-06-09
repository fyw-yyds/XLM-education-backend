package com.tianji.promotion.service.impl;

import com.tianji.api.dto.promotion.CouponDiscountDTO;
import com.tianji.api.dto.promotion.OrderCourseDTO;
import com.tianji.common.exceptions.BizIllegalException;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.promotion.domain.po.Coupon;
import com.tianji.promotion.domain.po.CouponScope;
import com.tianji.promotion.mapper.UserCouponMapper;
import com.tianji.promotion.service.ICouponScopeService;
import com.tianji.promotion.service.IDiscountService;
import com.tianji.promotion.strategy.discount.Discount;
import com.tianji.promotion.strategy.discount.DiscountStrategy;
import com.tianji.promotion.utils.PermuteUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class DiscountServiceImpl implements IDiscountService {

    private final UserCouponMapper userCouponMapper;
    private final ICouponScopeService couponScopeService;
    private final Executor discountSolutionExecutor;

    @Override
    public List<CouponDiscountDTO> findDiscountSolution(List<OrderCourseDTO> orderCourses) {
        //1 查询我可以使用的卷
        List<Coupon> coupons = userCouponMapper.queryMyCoupons(UserContext.getUser());
        if (CollUtils.isEmpty(coupons)){
            return CollUtils.emptyList();
        }

        //2 初筛
        //2.1 获取总单价
        int totalAmount = orderCourses.stream().mapToInt(OrderCourseDTO::getPrice).sum();
        //2.2 筛选可用卷
        List<Coupon> availableCoupon = coupons.stream()
                .filter(c -> DiscountStrategy.getDiscount(c.getDiscountType()).canUse(totalAmount, c))
                .collect(Collectors.toList());

        //3 排列组合
        Map<Coupon,List<OrderCourseDTO>> availableCouponMap = findAvailableCoupon(availableCoupon,orderCourses);
        if (CollUtils.isEmpty(availableCouponMap)){
            return CollUtils.emptyList();
        }
        //4 计算优惠明细方案
        availableCoupon = new ArrayList<>(availableCouponMap.keySet());
        List<List<Coupon>> solutions = PermuteUtil.permute(availableCoupon);
        // 添加单卷的方案
        for (Coupon coupon : availableCoupon) {
            solutions.add(List.of(coupon));
        }

        List<CouponDiscountDTO> list =
                Collections.synchronizedList(new ArrayList<>(solutions.size()));
        // 4.1.定义闭锁
        CountDownLatch countDownLatch = new CountDownLatch(solutions.size());
        for (List<Coupon> solution : solutions) {
            //4.2 异步计算
            CompletableFuture.supplyAsync(() ->
                    calculateSolutionDiscount(availableCouponMap,orderCourses,solution),discountSolutionExecutor)
                    .thenAccept(dto ->{
                        //4.3 提交任务结果
                        list.add(dto);
                        countDownLatch.countDown();
                    });
        }
        //4.4 等待运行结果
        try {
            countDownLatch.await(1, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            log.error("优惠方案计算被中断，",e.getMessage());
        }

        //5 筛选最优解

        return findBestDiscount(list);
    }

    private List<CouponDiscountDTO> findBestDiscount(List<CouponDiscountDTO> list) {
        //1 准备map记录最优解
        Map<String,CouponDiscountDTO> moreDiscountMap = new HashMap<>();
        Map<Integer,CouponDiscountDTO> lessSolutionMap = new HashMap<>();

        //2 遍历，筛选最优解
        for (CouponDiscountDTO solution : list) {
            //2.1 计算当前方案的id集合
            String ids = solution.getIds().stream().sorted(Long::compare)
                    .map(String::valueOf).collect(Collectors.joining(","));

            //2.2 比较用卷集合时，优惠金额是否最大
            CouponDiscountDTO best = moreDiscountMap.get(ids);
            if (best != null && best.getDiscountAmount() >= solution.getDiscountAmount()){
                continue;
            }

            //2.3 比较金额相同时，用卷数量是否最少
            best = lessSolutionMap.get(solution.getDiscountAmount());
            int size = solution.getIds().size();
            if ( size > 1 && best != null && best.getIds().size() <= size){
                continue;
            }

            //2.4 更新最优解
            moreDiscountMap.put(ids,solution);
            lessSolutionMap.put(solution.getDiscountAmount(),solution);
        }

        //3 求交集
        Collection<CouponDiscountDTO> bestSolution =
                CollUtils.intersection(moreDiscountMap.values(), lessSolutionMap.values());


        //4 按金额降序排序
        return bestSolution.stream()
                .sorted(Comparator.comparingInt(CouponDiscountDTO::getDiscountAmount).reversed())
                .collect(Collectors.toList());
    }

    private CouponDiscountDTO calculateSolutionDiscount(
            Map<Coupon, List<OrderCourseDTO>> couponMap, List<OrderCourseDTO> courses, List<Coupon> solution) {
        //1 初始化dto
        CouponDiscountDTO DTO = new CouponDiscountDTO();

        //2 初始化折扣明细的映射
        if (CollUtils.isEmpty(couponMap)){
            throw new BizIllegalException("2222222222222222222222");
        }
        Map<Long, Integer> detailMap = courses.stream().collect(Collectors.toMap(OrderCourseDTO::getId, oc -> 0));

        //3 计算折扣
        for (Coupon coupon : solution) {
            //3.1 获取用户卷限定范围对应的课程
            List<OrderCourseDTO> availableCourses  = couponMap.get(coupon);

            //3.2 计算课程总价（课程原价 - 折扣明细）
            int totalNum = availableCourses.stream().mapToInt(
                    ac -> ac.getPrice() - detailMap.get(ac.getId())
            ).sum();

            //3.3 判断是否可用
            Discount discount = DiscountStrategy.getDiscount(coupon.getDiscountType());
            if (!discount.canUse(totalNum,coupon)){
                continue;
            }
            int discountAmount = discount.calculateDiscount(totalNum, coupon);
            //3.4 计算优惠明细
            calculateDiscountDetails(detailMap,availableCourses,discountAmount,totalNum);

            DTO.getIds().add(coupon.getId());
            DTO.getRules().add(discount.getRule(coupon));
            DTO.setDiscountAmount(discountAmount + DTO.getDiscountAmount());
        }

        return DTO;
    }

    private void calculateDiscountDetails(Map<Long, Integer> detailMap, List<OrderCourseDTO> courses, Integer discountAmount, int totalNum) {
        int times = 0;
        int remainDiscount = discountAmount;
        for (OrderCourseDTO cours : courses) {
            times++;
            int discount = 0;
            if (times == courses.size()){
                // 最后一次计算折扣明细（总的折扣 - 之前折扣的和）
                discount = remainDiscount;

            }else {
                // 计算折扣明细（课程价格在总价中占的比例，乘以总的折扣）
                discount = discountAmount * cours.getPrice() / totalNum;
                remainDiscount -= discount;
            }
            detailMap.put(cours.getCateId(),discount + detailMap.get(cours.getId()));
        }

    }

    private Map<Coupon, List<OrderCourseDTO>> findAvailableCoupon(
            List<Coupon> coupons, List<OrderCourseDTO> courses) {
        Map<Coupon, List<OrderCourseDTO>> map = new HashMap<>(coupons.size());
        for (Coupon coupon : coupons) {
            //1 找出有优惠卷的可用课程
            List<OrderCourseDTO> AvailableCourses = courses;
            if (coupon.getSpecific()){
                List<CouponScope> scopes = couponScopeService.lambdaQuery().eq(CouponScope::getCouponId, coupon.getId()).list();
                Set<Long> scopeIds = scopes.stream().map(CouponScope::getBizId).collect(Collectors.toSet());
                // 筛选课程
                AvailableCourses = courses.stream()
                        .filter(c -> scopeIds.contains(c.getCateId())).collect(Collectors.toList());
            }
            if(CollUtils.isEmpty(AvailableCourses)){
                continue;
            }

            //2 计算课程总价
            int totalNum = courses.stream().mapToInt(OrderCourseDTO::getPrice).sum();

            //3 判断是否可用
            Discount discount = DiscountStrategy.getDiscount(coupon.getDiscountType());
            if (discount.canUse(totalNum, coupon)){
                map.put(coupon,AvailableCourses);
            }
        }

        return map;
    }
}

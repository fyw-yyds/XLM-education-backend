package com.tianji.promotion.controller;


import com.tianji.common.domain.dto.PageDTO;
import com.tianji.promotion.domain.dto.CouponFormDTO;
import com.tianji.promotion.domain.dto.CouponIssueFormDTO;
import com.tianji.promotion.domain.query.CouponQuery;
import com.tianji.promotion.domain.vo.CouponPageVO;
import com.tianji.promotion.domain.vo.CouponVO;
import com.tianji.promotion.service.ICouponScopeService;
import com.tianji.promotion.service.ICouponService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.List;

/**
 * <p>
 * 优惠券的规则信息 前端控制器
 * </p>
 *
 * @author auth
 * @since 2026-05-25
 */
@RestController
@RequestMapping("/coupons")
@Api(tags = "优惠卷相关接口")
@RequiredArgsConstructor
public class CouponController {

    private final ICouponService couponService;

    @ApiOperation("新增优惠卷")
    @PostMapping
    public void saveCoupon(@RequestBody @Valid CouponFormDTO dto){
        couponService.saveCoupon(dto);
    }

    @ApiOperation("分页查询优惠卷")
    @GetMapping("/page")
    public PageDTO<CouponPageVO> queryPageCoupon(CouponQuery query){
        return couponService.queryPageCoupon(query);
    }

    @ApiOperation("发放优惠卷")
    @PutMapping("/{id}/issue")
    public void beginIssue(@RequestBody @Valid CouponIssueFormDTO formDTO){
        couponService.beginIssue(formDTO);
    }

    @ApiOperation("查看优惠卷列表")
    @GetMapping("/list")
    public List<CouponVO> queryIssueIngCoupon(){
        return couponService.queryIssueIngCoupon();
    }

}

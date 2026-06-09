package com.tianji.api.client.promotion.fallback;

import com.tianji.api.client.promotion.promotionClient;
import com.tianji.api.dto.promotion.CouponDiscountDTO;
import com.tianji.api.dto.promotion.OrderCourseDTO;
import com.tianji.common.utils.CollUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;

import java.util.List;

@Slf4j
public class promotionClientFallback implements FallbackFactory<promotionClient> {

    @Override
    public promotionClient create(Throwable cause) {
        log.error("查询促销服务发生错误，",cause);
        return new promotionClient() {
            @Override
            public List<CouponDiscountDTO> findDiscountSolution(List<OrderCourseDTO> orderCourses) {
                return CollUtils.emptyList();
            }
        };
    }
}

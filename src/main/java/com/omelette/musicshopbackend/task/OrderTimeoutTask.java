package com.omelette.musicshopbackend.task;

import com.omelette.musicshopbackend.service.OrderService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 订单支付超时定时任务。
 *
 * <p>周期性扫描超过支付超时时长（10 分钟）仍未支付的订单，自动取消并回补下单时预扣的库存，
 * 避免长期未支付订单占用库存（对应 CLAUDE.md §6.3 中「下单预扣库存、取消回补库存」的闭环）。
 */
@Slf4j
@Component
public class OrderTimeoutTask {

    /** 扫描间隔（毫秒）：每 30 秒检查一次是否存在超时未支付的订单 */
    private static final long SCAN_INTERVAL_MILLIS = 30_000L;

    /** 订单业务服务 */
    @Autowired
    private OrderService orderService;

    /**
     * 定时扫描并取消超时未支付订单，回补其占用的库存。
     *
     * <p>采用固定延迟（上一次执行结束后再计时），避免单次执行耗时较长导致任务重叠执行。
     * 只有存在实际取消的订单时才记录日志，避免周期性的无意义日志刷屏。
     */
    @Scheduled(fixedDelay = SCAN_INTERVAL_MILLIS)
    public void cancelTimeoutOrders() {
        int canceled = orderService.cancelExpiredOrders();
        if (canceled > 0) {
            log.info("支付超时自动取消订单 {} 个，已回补库存", canceled);
        }
    }
}

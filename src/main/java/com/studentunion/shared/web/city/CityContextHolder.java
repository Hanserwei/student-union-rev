package com.studentunion.shared.web.city;

import java.util.Optional;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CityCode;

/**
 * 按 Servlet 分派线程保存城市上下文。绑定和清理由城市过滤器负责，
 * 即使使用虚拟线程，每次分派也必须通过 finally 清理线程局部状态。
 * 异步任务需要显式传递城市信息。
 */
public final class CityContextHolder {

    // 普通 ThreadLocal 保证子线程及异步任务不会隐式继承请求的城市上下文。
    private static final ThreadLocal<@Nullable CityCode> CITY = new ThreadLocal<>();

    private CityContextHolder() {
    }

    /**
     * 读取当前线程已绑定的城市，可用于判断是否具有 Servlet 请求上下文。
     *
     * @return 已绑定的城市，当前线程未绑定时为空
     */
    public static Optional<CityCode> currentCity() {
        return Optional.ofNullable(CITY.get());
    }

    /**
     * 获取必须存在的请求城市，供依赖城市路由的同步处理使用。
     *
     * @return 当前线程已绑定的城市
     * @throws IllegalStateException 当前线程未经过城市上下文绑定
     */
    public static CityCode requireCurrentCity() {
        return currentCity().orElseThrow(() ->
                new IllegalStateException("No city context is bound to the current request thread"));
    }

    static void set(CityCode city) {
        CITY.set(city);
    }

    static void clear() {
        CITY.remove();
    }
}

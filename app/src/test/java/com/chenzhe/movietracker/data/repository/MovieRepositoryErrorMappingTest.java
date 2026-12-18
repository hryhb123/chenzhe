package com.chenzhe.movietracker.data.repository;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.net.SocketTimeoutException;

/**
 * 错误翻译单元测试：网络类异常统一说「检查网络」，其余异常透出信息，空信息兜底。
 */
public class MovieRepositoryErrorMappingTest {

    @Test
    public void ioExceptionsMapToNetworkHint() {
        assertEquals("网络连接失败，请检查网络或代理设置后重试",
                MovieRepository.friendlyMessage(new IOException("connection reset")));
        // SocketTimeoutException 是 IOException 子类，同样按网络问题处理
        assertEquals("网络连接失败，请检查网络或代理设置后重试",
                MovieRepository.friendlyMessage(new SocketTimeoutException("timeout")));
    }

    @Test
    public void otherExceptionsSurfaceTheirMessage() {
        assertEquals("参数非法", MovieRepository.friendlyMessage(new IllegalArgumentException("参数非法")));
    }

    @Test
    public void blankOrNullMessageFallsBack() {
        assertTrue(MovieRepository.friendlyMessage(new RuntimeException()).contains("请稍后重试"));
        assertTrue(MovieRepository.friendlyMessage(new RuntimeException("   ")).contains("请稍后重试"));
    }
}

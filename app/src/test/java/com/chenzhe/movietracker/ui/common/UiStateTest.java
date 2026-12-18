package com.chenzhe.movietracker.ui.common;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import java.util.Collections;
import java.util.List;

/**
 * UiState 状态模型单元测试：四种工厂方法的状态/载荷约定，以及错误文案的兜底。
 */
public class UiStateTest {

    @Test
    public void loadingCarriesNothing() {
        UiState<String> state = UiState.loading();
        assertEquals(UiState.Status.LOADING, state.status);
        assertNull(state.data);
        assertNull(state.message);
    }

    @Test
    public void successCarriesDataVerbatim() {
        List<String> data = Collections.singletonList("a");
        UiState<List<String>> state = UiState.success(data);
        assertEquals(UiState.Status.SUCCESS, state.status);
        assertSame(data, state.data);
        assertNull(state.message);
    }

    @Test
    public void emptyCarriesNothing() {
        UiState<String> state = UiState.empty();
        assertEquals(UiState.Status.EMPTY, state.status);
        assertNull(state.data);
        assertNull(state.message);
    }

    @Test
    public void errorKeepsGivenMessage() {
        UiState<String> state = UiState.error("网络断了");
        assertEquals(UiState.Status.ERROR, state.status);
        assertNull(state.data);
        assertEquals("网络断了", state.message);
    }

    /** 空/空白错误信息要兜底成「未知错误」，UI 永远拿得到可展示的文案。 */
    @Test
    public void errorFallsBackWhenMessageBlank() {
        assertEquals("未知错误", UiState.error(null).message);
        assertEquals("未知错误", UiState.error("   ").message);
    }
}

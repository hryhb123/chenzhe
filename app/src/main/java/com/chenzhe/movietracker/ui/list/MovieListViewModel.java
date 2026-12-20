package com.chenzhe.movietracker.ui.list;

import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.chenzhe.movietracker.data.model.Movie;
import com.chenzhe.movietracker.data.repository.MovieRepository;
import com.chenzhe.movietracker.ui.common.UiState;

import java.util.List;

/**
 * 首页列表的 ViewModel：持有页面状态（LiveData）并负责发起请求。
 * <p>
 * 它不持有任何 Activity / View 引用，旋转屏幕时由 ViewModelStore 保留，
 * 页面重建后重新 observe 即可拿到上一次的状态，不会重复请求。
 * 步骤 6 起同一份状态还承载搜索结果：搜索防抖在这里做，视图层只转发文本变化。
 */
public class MovieListViewModel extends ViewModel {

    /** 连续击键的合并窗口：停手 400ms 才真正发请求，避免每个字母打一次接口。 */
    private static final long SEARCH_DEBOUNCE_MS = 400L;

    private final MutableLiveData<UiState<List<Movie>>> state = new MutableLiveData<>();
    private final MutableLiveData<String> activeQuery = new MutableLiveData<>("");
    private final MutableLiveData<Boolean> offlineHint = new MutableLiveData<>(false);

    /** 首页「最近热映」横滑区数据；null/空 = 该区隐藏（失败不影响主列表）。 */
    private final MutableLiveData<List<Movie>> nowPlaying = new MutableLiveData<>();

    private MovieRepository.Handle requestHandle;
    private MovieRepository.Handle nowPlayingHandle;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingSearch;

    public LiveData<UiState<List<Movie>>> getState() {
        return state;
    }

    /** 当前列表是否来自离线缓存（网络失败后的降级数据），视图层据此显示提示条。 */
    public LiveData<Boolean> getOfflineHint() {
        return offlineHint;
    }

    /** 「最近热映」区数据。 */
    public LiveData<List<Movie>> getNowPlaying() {
        return nowPlaying;
    }

    /**
     * 拉取正在热映。与主列表请求互不干扰：它失败只让横滑区隐藏，
     * 也不改写 offlineHint（主列表才是离线态的判据）。
     */
    public void loadNowPlaying() {
        if (nowPlayingHandle != null) {
            nowPlayingHandle.cancel();
        }
        nowPlayingHandle = MovieRepository.get().loadNowPlaying(
                new MovieRepository.ResultCallback<List<Movie>>() {
                    @Override
                    public void onSuccess(List<Movie> data) {
                        nowPlaying.postValue(data);
                    }

                    @Override
                    public void onOfflineSuccess(List<Movie> data) {
                        nowPlaying.postValue(data);
                    }

                    @Override
                    public void onError(String message) {
                        nowPlaying.postValue(java.util.Collections.emptyList());
                    }
                });
    }

    /** 加载热门影视列表；重复调用会先取消上一次未完成的请求。 */
    public void loadPopularMovies() {
        cancelPendingSearch();
        cancelRequest();
        activeQuery.setValue("");
        state.setValue(UiState.loading());
        requestHandle = MovieRepository.get()
                .loadPopularMovies(new MovieRepository.ResultCallback<List<Movie>>() {
                    @Override
                    public void onSuccess(List<Movie> data) {
                        offlineHint.postValue(false);
                        renderData(data);
                    }

                    @Override
                    public void onOfflineSuccess(List<Movie> data) {
                        // 不能复用 onSuccess：它会把提示位覆写回 false
                        offlineHint.postValue(true);
                        renderData(data);
                    }

                    @Override
                    public void onError(String message) {
                        offlineHint.postValue(false);
                        state.postValue(UiState.error(message));
                    }
                });
    }

    /**
     * 搜索框文本变化入口：清空回到热门列表，非空则进入防抖搜索。
     * 防抖期间再次输入会合并为最后一次关键词。
     */
    public void onQueryChanged(String keyword) {
        if (keyword == null || keyword.trim().isEmpty()) {
            loadPopularMovies();
            return;
        }
        cancelPendingSearch();
        final String trimmed = keyword.trim();
        pendingSearch = () -> searchNow(trimmed);
        mainHandler.postDelayed(pendingSearch, SEARCH_DEBOUNCE_MS);
    }

    /** 立即执行搜索（键盘「搜索」键 / 防抖到期），会取消上一个列表或搜索请求。 */
    public void searchNow(String keyword) {
        cancelPendingSearch();
        cancelRequest();
        activeQuery.setValue(keyword == null ? "" : keyword.trim());
        state.setValue(UiState.loading());
        requestHandle = MovieRepository.get()
                .loadSearchResults(keyword, new MovieRepository.ResultCallback<List<Movie>>() {
                    @Override
                    public void onSuccess(List<Movie> data) {
                        offlineHint.postValue(false);
                        renderData(data);
                    }

                    @Override
                    public void onOfflineSuccess(List<Movie> data) {
                        // 不能复用 onSuccess：它会把提示位覆写回 false
                        offlineHint.postValue(true);
                        renderData(data);
                    }

                    @Override
                    public void onError(String message) {
                        offlineHint.postValue(false);
                        state.postValue(UiState.error(message));
                    }
                });
    }

    /** 当前搜索词；空串表示处于「热门列表」态。视图层据此区分空结果文案。 */
    public LiveData<String> getActiveQuery() {
        return activeQuery;
    }

    /** 在线/离线成功共用的渲染:空数据走空态,非空走列表。 */
    private void renderData(List<Movie> data) {
        if (data == null || data.isEmpty()) {
            state.postValue(UiState.empty());
        } else {
            state.postValue(UiState.success(data));
        }
    }

    private void cancelPendingSearch() {
        if (pendingSearch != null) {
            mainHandler.removeCallbacks(pendingSearch);
            pendingSearch = null;
        }
    }

    private void cancelRequest() {
        if (requestHandle != null) {
            requestHandle.cancel();
            requestHandle = null;
        }
        if (nowPlayingHandle != null) {
            nowPlayingHandle.cancel();
            nowPlayingHandle = null;
        }
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        // 页面真正销毁时取消请求，防止后台回调继续持有已结束的 ViewModel
        cancelPendingSearch();
        cancelRequest();
    }
}

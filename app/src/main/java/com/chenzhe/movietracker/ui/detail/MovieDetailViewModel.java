package com.chenzhe.movietracker.ui.detail;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;

import com.chenzhe.movietracker.data.local.MovieMapper;
import com.chenzhe.movietracker.data.local.entity.MovieEntity;
import com.chenzhe.movietracker.data.local.entity.ReminderEntity;
import com.chenzhe.movietracker.data.model.MovieDetail;
import com.chenzhe.movietracker.data.repository.MovieRepository;
import com.chenzhe.movietracker.data.repository.ReminderRepository;
import com.chenzhe.movietracker.data.repository.WatchlistRepository;
import com.chenzhe.movietracker.ui.common.UiState;

/**
 * 详情页 ViewModel：网络详情 + 本地看单/评分/上映提醒状态。
 * <p>
 * 详情数据来自 {@link MovieRepository}（子线程请求），
 * 看单、评分与提醒状态来自 Room LiveData，
 * 任何一处变化都会自动推送到界面，不需要手动调用刷新。
 */
public class MovieDetailViewModel extends AndroidViewModel {

    private final MutableLiveData<UiState<MovieDetail>> state = new MutableLiveData<>();
    private final MutableLiveData<Boolean> offlineHint = new MutableLiveData<>(false);

    private MovieRepository.Handle requestHandle;

    /** 详情失败时查本地库的兜底线程（Room 查询不能上主线程）。 */
    private final java.util.concurrent.ExecutorService ioExecutor =
            java.util.concurrent.Executors.newSingleThreadExecutor();

    /**
     * 当前已绑定本地状态（看单/评分）的影视 id。
     * 与网络请求的 id 分开记录，避免「先请求详情、再绑定本地状态」时互相覆盖。
     */
    private int boundMovieId = -1;

    /** 详情请求对应的影视 id，用于避免重复请求。 */
    private int loadedId = -1;

    private final WatchlistRepository watchlistRepository;
    private final ReminderRepository reminderRepository;

    /**
     * 本地状态统一经 Mediator 转发：onNewIntent 换绑另一部影视时只需切源，
     * Activity 里 onCreate 注册的观察器始终有效。
     */
    private final MediatorLiveData<Boolean> inWatchlist = new MediatorLiveData<>();
    private final MediatorLiveData<Integer> myScore = new MediatorLiveData<>();
    private final MediatorLiveData<ReminderEntity> reminder = new MediatorLiveData<>();
    private LiveData<Boolean> inWatchlistSource;
    private LiveData<Integer> myScoreSource;
    private LiveData<ReminderEntity> reminderSource;

    /** 两个仓库的错误统一并到一个流，界面只需观察一处。 */
    private final MediatorLiveData<String> mergedError = new MediatorLiveData<>();

    public MovieDetailViewModel(@NonNull Application application) {
        super(application);
        this.watchlistRepository = WatchlistRepository.get(application);
        this.reminderRepository = ReminderRepository.get(application);
        mergedError.addSource(watchlistRepository.getLastError(), v -> {
            if (v != null) {
                mergedError.setValue(v);
            }
        });
        mergedError.addSource(reminderRepository.getLastError(), v -> {
            if (v != null) {
                mergedError.setValue(v);
            }
        });
    }

    public LiveData<UiState<MovieDetail>> getState() {
        return state;
    }

    /** 详情是否来自离线缓存（断网降级），视图层据此提示。 */
    public LiveData<Boolean> getOfflineHint() {
        return offlineHint;
    }

    /** 加载指定影视的详情；同一部电影且已成功加载过时不重复请求。 */
    public void loadMovieDetail(int movieId) {
        if (movieId == loadedId && state.getValue() != null
                && state.getValue().status == UiState.Status.SUCCESS) {
            return;
        }
        cancelRequest();
        loadedId = movieId;
        state.setValue(UiState.loading());
        requestHandle = MovieRepository.get()
                .loadMovieDetail(movieId, new MovieRepository.ResultCallback<MovieDetail>() {
                    @Override
                    public void onSuccess(MovieDetail data) {
                        offlineHint.postValue(false);
                        renderDetail(data);
                    }

                    @Override
                    public void onOfflineSuccess(MovieDetail data) {
                        // 不能复用 onSuccess：它会把提示位覆写回 false
                        offlineHint.postValue(true);
                        renderDetail(data);
                    }

                    @Override
                    public void onError(String message) {
                        // 网络与 HTTP 缓存都拿不到：若这部电影在本地库（看单/评分/提醒留档），
                        // 用本地数据兜底渲染，而不是整页报错
                        ioExecutor.execute(() -> {
                            MovieEntity entity = com.chenzhe.movietracker.data.local.AppDatabase
                                    .get(getApplication()).movieDao().findById(movieId);
                            if (entity != null) {
                                offlineHint.postValue(true);
                                state.postValue(UiState.success(MovieMapper.toDetail(entity)));
                            } else {
                                offlineHint.postValue(false);
                                state.postValue(UiState.error(message));
                            }
                        });
                    }
                });
    }

    /** 在线/离线成功共用的详情渲染。 */
    private void renderDetail(MovieDetail data) {
        if (data == null) {
            state.postValue(UiState.empty());
        } else {
            state.postValue(UiState.success(data));
        }
    }

    // ------------------------------------------------------------ 看单与评分

    /** 绑定某部影视的本地状态（看单 + 我的评分 + 上映提醒），换片时切换数据源。 */
    public void bindLocalState(int movieId) {
        if (movieId == boundMovieId && inWatchlistSource != null) {
            return;
        }
        boundMovieId = movieId;
        if (inWatchlistSource != null) {
            inWatchlist.removeSource(inWatchlistSource);
        }
        inWatchlistSource = watchlistRepository.observeInWatchlist(movieId);
        inWatchlist.addSource(inWatchlistSource, inWatchlist::setValue);

        if (myScoreSource != null) {
            myScore.removeSource(myScoreSource);
        }
        myScoreSource = watchlistRepository.observeMyScore(movieId);
        myScore.addSource(myScoreSource, myScore::setValue);

        if (reminderSource != null) {
            reminder.removeSource(reminderSource);
        }
        reminderSource = reminderRepository.observeReminder(movieId);
        reminder.addSource(reminderSource, reminder::setValue);
    }

    public LiveData<Boolean> getInWatchlist() {
        return inWatchlist;
    }

    public LiveData<Integer> getMyScore() {
        return myScore;
    }

    public LiveData<ReminderEntity> getReminder() {
        return reminder;
    }

    public LiveData<String> getLastError() {
        return mergedError;
    }

    public void clearError() {
        watchlistRepository.clearError();
        reminderRepository.clearError();
        mergedError.setValue(null);
    }

    /** 「设置 / 关闭上映提醒」：规则计算与写库都在仓库子线程，同时注册周期任务。 */
    public void setReminder(MovieDetail detail, boolean enable) {
        if (detail == null) {
            return;
        }
        reminderRepository.setReminder(getApplication(), detail, enable);
    }

    /** 「加入 / 移出看单」：写入在仓库的子线程队列中执行。 */
    public void toggleWatchlist(MovieDetail detail, boolean currentlyInWatchlist) {
        if (detail == null) {
            return;
        }
        if (currentlyInWatchlist) {
            watchlistRepository.removeFromWatchlist(detail.getId());
        } else {
            watchlistRepository.addToWatchlist(MovieMapper.toMovie(MovieMapper.toEntity(detail)));
        }
    }

    /** 保存评分（1~10）。 */
    public void rate(MovieDetail detail, int score) {
        watchlistRepository.rateMovie(detail, score);
    }

    /** 清除评分。 */
    public void clearRating(MovieDetail detail) {
        if (detail != null) {
            watchlistRepository.clearRating(detail.getId());
        }
    }

    private void cancelRequest() {
        if (requestHandle != null) {
            requestHandle.cancel();
            requestHandle = null;
        }
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        cancelRequest();
        ioExecutor.shutdownNow();
    }
}
package com.chenzhe.movietracker.ui.detail;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.chenzhe.movietracker.R;
import com.chenzhe.movietracker.data.local.entity.RatingEntity;
import com.chenzhe.movietracker.data.local.entity.ReminderEntity;
import com.chenzhe.movietracker.data.model.Genre;
import com.chenzhe.movietracker.data.model.MovieDetail;
import com.chenzhe.movietracker.ui.common.UiState;
import com.chenzhe.movietracker.ui.watchlist.WatchlistActivity;
import com.chenzhe.movietracker.util.ImageLoader;
import com.chenzhe.movietracker.util.InsetsHelper;
import com.chenzhe.movietracker.util.PosterUrls;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.slider.Slider;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 影视详情页：从列表点击进入，展示海报、基本信息、题材与简介。
 * <p>
 * 与列表页同一套状态模型（加载 / 成功 / 错误），网络失败时显示重试而不是白屏。
 */
public class MovieDetailActivity extends AppCompatActivity {

    private static final String EXTRA_MOVIE_ID = "extra_movie_id";
    private static final String EXTRA_MOVIE_TITLE = "extra_movie_title";

    public static Intent createIntent(Context context, int movieId, String title) {
        Intent intent = new Intent(context, MovieDetailActivity.class);
        intent.putExtra(EXTRA_MOVIE_ID, movieId);
        intent.putExtra(EXTRA_MOVIE_TITLE, title);
        return intent;
    }

    private MovieDetailViewModel viewModel;
    private int movieId;

    private View contentView;
    private View loadingView;
    private View errorView;
    private TextView errorMessageView;
    private TextView titleView;
    private TextView taglineView;
    private TextView scoreView;
    private TextView scoreVotesView;
    private TextView statusView;
    private com.google.android.material.chip.ChipGroup chipGroup;
    private TextView infoDateView;
    private TextView infoRuntimeView;
    private TextView infoOriginalView;
    private TextView infoLanguageView;
    private TextView overviewView;
    private ImageView backdropView;
    private ImageView placeholderView;

    private MaterialButton watchlistButton;
    private TextView myScoreView;
    private Slider scoreSlider;
    private MaterialButton saveRatingButton;
    private MaterialButton clearRatingButton;

    private MaterialButton reminderButton;
    private TextView reminderHint;

    /** 最近一次成功渲染的详情，评分/看单操作需要它的完整信息才能写入数据库。 */
    private MovieDetail currentDetail;
    private boolean inWatchlist;

    /** 当前影视的提醒行；null = 从未设置过。 */
    private ReminderEntity currentReminder;

    /** 「相似电影」横滑区：直接走仓库（区块级降级：失败只隐藏自己，不进状态机）。 */
    private View similarSection;
    private com.chenzhe.movietracker.ui.list.PosterRowAdapter similarAdapter;
    private com.chenzhe.movietracker.data.repository.MovieRepository.Handle similarHandle;

    /** POST_NOTIFICATIONS 授权结果回调。 */
    private ActivityResultLauncher<String> permissionLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_movie_detail);

        movieId = getIntent().getIntExtra(EXTRA_MOVIE_ID, -1);
        String initialTitle = getIntent().getStringExtra(EXTRA_MOVIE_TITLE);

        Toolbar toolbar = findViewById(R.id.toolbar_detail);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            // 标题改压在头图上，工具栏只留返回键
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }
        toolbar.setNavigationOnClickListener(v -> finish());
        setTitle(initialTitle == null ? getString(R.string.detail_title) : initialTitle);

        InsetsHelper.applySystemBarInsets(findViewById(R.id.root_detail));

        contentView = findViewById(R.id.view_detail_content);
        loadingView = findViewById(R.id.view_detail_loading);
        errorView = findViewById(R.id.view_detail_error);
        errorMessageView = findViewById(R.id.text_detail_error_message);
        titleView = findViewById(R.id.text_detail_title);
        taglineView = findViewById(R.id.text_detail_tagline);
        scoreView = findViewById(R.id.text_detail_score);
        scoreVotesView = findViewById(R.id.text_detail_score_votes);
        statusView = findViewById(R.id.text_detail_status);
        chipGroup = findViewById(R.id.chipgroup_genres);
        infoDateView = findViewById(R.id.text_info_date);
        infoRuntimeView = findViewById(R.id.text_info_runtime);
        infoOriginalView = findViewById(R.id.text_info_original);
        infoLanguageView = findViewById(R.id.text_info_language);
        overviewView = findViewById(R.id.text_detail_overview);
        backdropView = findViewById(R.id.image_detail_backdrop);
        placeholderView = findViewById(R.id.image_detail_placeholder);

        watchlistButton = findViewById(R.id.button_watchlist);
        myScoreView = findViewById(R.id.text_my_score);
        scoreSlider = findViewById(R.id.slider_score);
        saveRatingButton = findViewById(R.id.button_save_rating);
        clearRatingButton = findViewById(R.id.button_clear_rating);
        reminderButton = findViewById(R.id.button_reminder);
        reminderHint = findViewById(R.id.text_reminder_hint);

        similarSection = findViewById(R.id.section_similar);
        similarAdapter = new com.chenzhe.movietracker.ui.list.PosterRowAdapter(
                movie -> startActivity(createIntent(this, movie.getId(), movie.getTitle())));
        androidx.recyclerview.widget.RecyclerView similarRecycler =
                findViewById(R.id.recycler_similar);
        similarRecycler.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(
                this, androidx.recyclerview.widget.LinearLayoutManager.HORIZONTAL, false));
        similarRecycler.setAdapter(similarAdapter);

        permissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), granted -> {
                    if (granted && currentDetail != null && !reminderEnabled()) {
                        applyReminder(true);
                    } else {
                        // 拒绝也一切照常：只刷新提示文案，其他功能不受影响
                        updateReminderUi();
                    }
                });

        reminderButton.setOnClickListener(v -> {
            if (currentDetail == null) {
                return;
            }
            if (reminderEnabled() && notificationsAllowed()) {
                applyReminder(false);   // 正常关闭
            } else if (!reminderEnabled() && notificationsAllowed()) {
                applyReminder(true);    // 正常开启
            } else {
                // 没通知权限（含开启后被撤回）：点击 = 尝试补授权
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        });

        watchlistButton.setOnClickListener(v -> {
            if (currentDetail == null) {
                return;
            }
            viewModel.toggleWatchlist(currentDetail, inWatchlist);
            Toast.makeText(this,
                    inWatchlist ? R.string.toast_removed_from_watchlist
                            : R.string.toast_added_to_watchlist,
                    Toast.LENGTH_SHORT).show();
        });

        saveRatingButton.setOnClickListener(v -> {
            if (currentDetail == null) {
                return;
            }
            int score = Math.round(scoreSlider.getValue());
            viewModel.rate(currentDetail, score);
            Toast.makeText(this, R.string.toast_rating_saved, Toast.LENGTH_SHORT).show();
        });

        clearRatingButton.setOnClickListener(v -> {
            if (currentDetail == null) {
                return;
            }
            viewModel.clearRating(currentDetail);
            Toast.makeText(this, R.string.toast_rating_cleared, Toast.LENGTH_SHORT).show();
        });

        findViewById(R.id.button_share).setOnClickListener(v -> {
            if (currentDetail == null) {
                return;
            }
            String score = currentDetail.getVoteAverage() > 0
                    ? String.format(Locale.CHINA, "%.1f", currentDetail.getVoteAverage())
                    : "--";
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("text/plain");
            share.putExtra(Intent.EXTRA_TEXT,
                    getString(R.string.share_text, currentDetail.getTitle(), score));
            startActivity(Intent.createChooser(share, getString(R.string.detail_share)));
        });

        findViewById(R.id.button_detail_retry).setOnClickListener(v -> {
            if (movieId > 0) {
                viewModel.loadMovieDetail(movieId);
            }
        });

        if (movieId <= 0) {
            renderError(getString(R.string.detail_error_invalid_id));
            return;
        }

        viewModel = new ViewModelProvider(this).get(MovieDetailViewModel.class);
        viewModel.bindLocalState(movieId);
        viewModel.getState().observe(this, this::render);
        viewModel.getOfflineHint().observe(this, offline -> {
            if (offline != null && offline) {
                Toast.makeText(this, R.string.offline_notice, Toast.LENGTH_SHORT).show();
            }
        });

        // 看单状态：数据库一变化（本页或看单页操作）就自动回调，按钮文字随之切换
        viewModel.getInWatchlist().observe(this, value -> {
            inWatchlist = value != null && value;
            updateWatchlistButton();
        });

        // 我的评分：评分变化后同步滑块与文字
        viewModel.getMyScore().observe(this, this::renderMyScore);

        // 上映提醒：行数据一变（开启/关闭/重进）按钮与提示即时同步
        viewModel.getReminder().observe(this, value -> {
            currentReminder = value;
            updateReminderUi();
        });

        // 写库失败（极少见，如磁盘写满）时提示，不静默失败
        viewModel.getLastError().observe(this, message -> {
            if (message != null && !message.isEmpty()) {
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                viewModel.clearError();
            }
        });

        if (viewModel.getState().getValue() == null) {
            viewModel.loadMovieDetail(movieId);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // singleTop 复用本页时（如小组件连点不同影片）：换绑新片并重新加载，不叠新实例
        setIntent(intent);
        int newId = intent.getIntExtra(EXTRA_MOVIE_ID, -1);
        if (newId <= 0 || newId == movieId) {
            return;
        }
        movieId = newId;
        currentDetail = null;
        similarSection.setVisibility(View.GONE);
        String title = intent.getStringExtra(EXTRA_MOVIE_TITLE);
        setTitle(title == null ? getString(R.string.detail_title) : title);
        viewModel.bindLocalState(newId);
        viewModel.loadMovieDetail(newId);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 从看单页返回时看单可能已被移出，按钮状态由 LiveData 自动纠正
        updateWatchlistButton();
        // 从系统设置页返回时通知权限可能已变化，重算提示
        updateReminderUi();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (similarHandle != null) {
            similarHandle.cancel();
            similarHandle = null;
        }
    }

    /** 相似推荐：详情渲染成功后顺带拉取；失败/为空都只收起本区，不打扰主内容。 */
    private void loadSimilar(int id) {
        if (similarHandle != null) {
            similarHandle.cancel();
        }
        similarHandle = com.chenzhe.movietracker.data.repository.MovieRepository.get()
                .loadSimilarMovies(id, new com.chenzhe.movietracker.data.repository.MovieRepository
                        .ResultCallback<java.util.List<com.chenzhe.movietracker.data.model.Movie>>() {
                    @Override
                    public void onSuccess(java.util.List<com.chenzhe.movietracker.data.model.Movie> data) {
                        renderSimilar(data);
                    }

                    @Override
                    public void onOfflineSuccess(java.util.List<com.chenzhe.movietracker.data.model.Movie> data) {
                        // 离线的相似区照常展示（顶部/Toast 已有离线提示，不重复打扰）
                        renderSimilar(data);
                    }

                    @Override
                    public void onError(String message) {
                        renderSimilar(null);
                    }
                });
    }

    /** mock 通路的回调在后台线程，统一贴回主线程再动视图。 */
    private void renderSimilar(java.util.List<com.chenzhe.movietracker.data.model.Movie> data) {
        runOnUiThread(() -> {
            if (data == null || data.isEmpty()) {
                similarSection.setVisibility(View.GONE);
            } else {
                similarAdapter.submitList(data);
                similarSection.setVisibility(View.VISIBLE);
            }
        });
    }

    // ------------------------------------------------------------ 上映提醒

    private boolean reminderEnabled() {
        return currentReminder != null && currentReminder.isEnabled();
    }

    /** Android 13+ 的 POST_NOTIFICATIONS 与渠道开关的统一判断（同 ReminderNotifier.canPost）。 */
    private boolean notificationsAllowed() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        return NotificationManagerCompat.from(this).areNotificationsEnabled();
    }

    private void applyReminder(boolean enable) {
        if (currentDetail == null) {
            return;
        }
        viewModel.setReminder(currentDetail, enable);
        if (enable && currentDetail.getReleaseDate() != null) {
            Toast.makeText(this, R.string.toast_reminder_on, Toast.LENGTH_SHORT).show();
        } else if (!enable) {
            Toast.makeText(this, R.string.toast_reminder_off, Toast.LENGTH_SHORT).show();
        }
        // 日期无效时仓库会推 lastError，这里不重复提示
    }

    private void updateReminderUi() {
        if (reminderButton == null || reminderHint == null) {
            return;
        }
        boolean enabled = reminderEnabled();
        reminderButton.setText(enabled
                ? R.string.detail_remove_reminder
                : R.string.detail_add_reminder);

        if (!notificationsAllowed()) {
            // 权限降级提示：明确告知提醒无法送达，其余功能不受影响
            reminderHint.setText(R.string.reminder_warn_no_permission);
            reminderHint.setTextColor(ContextCompat.getColor(this, R.color.error_text));
            return;
        }
        reminderHint.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        if (enabled) {
            long remindAt = currentReminder.getRemindAt();
            if (remindAt > System.currentTimeMillis()) {
                String text = new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA)
                        .format(new Date(remindAt));
                reminderHint.setText(getString(R.string.reminder_hint_time, text));
            } else {
                reminderHint.setText(R.string.reminder_hint_due_soon);
            }
        } else {
            reminderHint.setText(R.string.reminder_hint_default);
        }
    }

    private void updateWatchlistButton() {
        if (watchlistButton == null) {
            return;
        }
        watchlistButton.setText(inWatchlist
                ? R.string.detail_remove_from_watchlist
                : R.string.detail_add_to_watchlist);
    }

    private void renderMyScore(Integer score) {
        if (score == null) {
            myScoreView.setText(R.string.detail_my_score_none);
            clearRatingButton.setEnabled(false);
            return;
        }
        myScoreView.setText(getString(R.string.detail_my_score_value, score));
        clearRatingButton.setEnabled(true);
        // 用户正在拖动时不要覆盖其位置
        if (!scoreSlider.isFocused()) {
            scoreSlider.setValue(score);
        }
    }

    private void render(UiState<MovieDetail> state) {
        if (state == null) {
            return;
        }
        boolean loading = state.status == UiState.Status.LOADING;
        boolean error = state.status == UiState.Status.ERROR || state.status == UiState.Status.EMPTY;
        boolean success = state.status == UiState.Status.SUCCESS;

        loadingView.setVisibility(loading ? View.VISIBLE : View.GONE);
        errorView.setVisibility(error ? View.VISIBLE : View.GONE);
        contentView.setVisibility(success ? View.VISIBLE : View.GONE);

        if (error) {
            errorMessageView.setText(state.message == null
                    ? getString(R.string.detail_empty)
                    : state.message);
        } else if (success && state.data != null) {
            bind(state.data);
        }
    }

    private void renderError(String message) {
        loadingView.setVisibility(View.GONE);
        contentView.setVisibility(View.GONE);
        errorView.setVisibility(View.VISIBLE);
        errorMessageView.setText(message);
    }

    private void bind(MovieDetail detail) {
        currentDetail = detail;
        titleView.setText(detail.getTitle());

        if (TextUtils.isEmpty(detail.getTagline())) {
            taglineView.setVisibility(View.GONE);
        } else {
            taglineView.setVisibility(View.VISIBLE);
            taglineView.setText(detail.getTagline());
        }

        // 头图上的大评分圆环
        if (detail.getVoteAverage() > 0) {
            scoreView.setVisibility(View.VISIBLE);
            scoreView.setText(String.format(Locale.CHINA, "%.1f", detail.getVoteAverage()));
            if (detail.getVoteCount() > 0) {
                scoreVotesView.setVisibility(View.VISIBLE);
                scoreVotesView.setText(getString(R.string.detail_score_votes, detail.getVoteCount()));
            } else {
                scoreVotesView.setVisibility(View.GONE);
            }
        } else {
            scoreView.setVisibility(View.GONE);
            scoreVotesView.setVisibility(View.GONE);
        }

        // 制作状态胶囊
        String status = com.chenzhe.movietracker.util.DetailLabels.status(detail.getStatus());
        if (status == null) {
            statusView.setVisibility(View.GONE);
        } else {
            statusView.setVisibility(View.VISIBLE);
            statusView.setText(status);
        }

        bindGenreChips(detail.getGenres());
        bindInfoCard(detail);
        loadSimilar(detail.getId());

        overviewView.setText(TextUtils.isEmpty(detail.getOverview())
                ? getString(R.string.detail_no_overview)
                : detail.getOverview());

        String imageUrl = PosterUrls.backdrop(detail.getBackdropPath() != null
                ? detail.getBackdropPath()
                : detail.getPosterPath());
        placeholderView.setVisibility(imageUrl == null ? View.VISIBLE : View.GONE);
        ImageLoader.load(backdropView, imageUrl);
    }

    /** 类型从「科幻 / 冒险」纯文本升级为可扫读的胶囊。 */
    private void bindGenreChips(List<Genre> genres) {
        chipGroup.removeAllViews();
        if (genres == null || genres.isEmpty()) {
            chipGroup.setVisibility(View.GONE);
            return;
        }
        chipGroup.setVisibility(View.VISIBLE);
        for (Genre genre : genres) {
            if (genre == null || TextUtils.isEmpty(genre.getName())) {
                continue;
            }
            com.google.android.material.chip.Chip chip =
                    new com.google.android.material.chip.Chip(this);
            chip.setText(genre.getName());
            chip.setCheckable(false);
            chip.setClickable(false);
            chip.setCloseIconVisible(false);
            chip.setChipBackgroundColorResource(R.color.chip_genre_bg);
            chip.setTextColor(ContextCompat.getColor(this, R.color.brand_primary));
            chip.setChipStrokeWidth(0f);
            chip.setTextSize(12f);
            chipGroup.addView(chip);
        }
    }

    /** 基本信息 2×2：上映日期 / 片长 / 原名 / 原语言，缺值统一显示「未知」。 */
    private void bindInfoCard(MovieDetail detail) {
        String unknown = getString(R.string.detail_value_unknown);
        infoDateView.setText(TextUtils.isEmpty(detail.getReleaseDate())
                ? unknown : detail.getReleaseDate());
        infoRuntimeView.setText(detail.getRuntime() > 0
                ? getString(R.string.detail_runtime, detail.getRuntime()) : unknown);
        String original = detail.getOriginalTitle();
        infoOriginalView.setText(TextUtils.isEmpty(original) || original.equals(detail.getTitle())
                ? unknown : original);
        String language = com.chenzhe.movietracker.util.DetailLabels.language(detail.getOriginalLanguage());
        infoLanguageView.setText(language == null ? unknown : language);
    }
}

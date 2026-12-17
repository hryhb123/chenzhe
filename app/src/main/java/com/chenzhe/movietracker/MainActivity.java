package com.chenzhe.movietracker;

import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.chenzhe.movietracker.data.mock.MockScenario;
import com.chenzhe.movietracker.data.model.Movie;
import com.chenzhe.movietracker.data.remote.ApiConfig;
import com.chenzhe.movietracker.ui.common.UiState;
import com.chenzhe.movietracker.ui.detail.MovieDetailActivity;
import com.chenzhe.movietracker.ui.list.MovieAdapter;
import com.chenzhe.movietracker.ui.list.MovieListViewModel;
import com.chenzhe.movietracker.ui.watchlist.WatchlistActivity;
import com.chenzhe.movietracker.util.InsetsHelper;

import java.util.List;

/**
 * 首页：热门影视列表（MVVM 的 View 层）。
 * <p>
 * 只做两件事：把用户操作交给 ViewModel，把 ViewModel 的 LiveData 状态渲染成界面。
 * 加载 / 空 / 错误 三种状态各有一个独立视图，任何状态都不会出现白屏。
 */
public class MainActivity extends AppCompatActivity implements MovieAdapter.OnMovieClickListener {

    private MovieListViewModel viewModel;
    private MovieAdapter adapter;

    private RecyclerView recyclerView;
    private View loadingView;
    private View emptyView;
    private View errorView;
    private TextView errorMessageView;
    private TextView emptyTitleView;
    private TextView emptyDescView;
    private TextView mockNoticeView;

    /** 当前搜索词（与 ViewModel 同步），只用于渲染空结果文案。 */
    private String activeQuery = "";

    private boolean keylessMode;
    private boolean offlineData;

    /** 示例数据 / 离线缓存两种提示互斥，示例模式优先展示。 */
    private void renderNotice() {
        if (keylessMode) {
            mockNoticeView.setText(R.string.mock_notice);
            mockNoticeView.setVisibility(View.VISIBLE);
        } else if (offlineData) {
            mockNoticeView.setText(R.string.offline_notice);
            mockNoticeView.setVisibility(View.VISIBLE);
        } else {
            mockNoticeView.setVisibility(View.GONE);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        InsetsHelper.applySystemBarInsets(findViewById(R.id.root_main));

        recyclerView = findViewById(R.id.recycler_movies);
        loadingView = findViewById(R.id.view_loading);
        emptyView = findViewById(R.id.view_empty);
        errorView = findViewById(R.id.view_error);
        errorMessageView = findViewById(R.id.text_error_message);
        emptyTitleView = findViewById(R.id.text_empty_title);
        emptyDescView = findViewById(R.id.text_empty_desc);
        mockNoticeView = findViewById(R.id.text_mock_notice);

        adapter = new MovieAdapter(this);
        recyclerView.setLayoutManager(new GridLayoutManager(this, 2));
        recyclerView.setAdapter(adapter);
        recyclerView.setHasFixedSize(true);

        findViewById(R.id.button_retry).setOnClickListener(v -> {
            // 错误重试保持当前语境：搜索态重搜，热门态重载
            if (activeQuery.isEmpty()) {
                viewModel.loadPopularMovies();
            } else {
                viewModel.searchNow(activeQuery);
            }
        });

        // 提示条两种来源：未配置 Key（示例数据）/ 断网降级（离线缓存），复用同一条
        keylessMode = !ApiConfig.hasApiKey();

        viewModel = new ViewModelProvider(this).get(MovieListViewModel.class);
        viewModel.getState().observe(this, this::render);
        viewModel.getOfflineHint().observe(this, offline -> {
            offlineData = offline != null && offline;
            renderNotice();
        });
        renderNotice();
        viewModel.getActiveQuery().observe(this, query -> {
            activeQuery = query == null ? "" : query;
            // 旋转后本观察器晚于状态观察器就绪：空态文案要按恢复的搜索词重算一次
            render(viewModel.getState().getValue());
        });

        // 首次进入才发起请求；旋转屏幕后 ViewModel 里已有状态，直接复用
        if (viewModel.getState().getValue() == null) {
            viewModel.loadPopularMovies();
        }
    }

    /** 把状态渲染成界面：同一时刻只显示一种状态视图。 */
    private void render(UiState<List<Movie>> state) {
        if (state == null) {
            return;
        }
        boolean loading = state.status == UiState.Status.LOADING;
        boolean empty = state.status == UiState.Status.EMPTY;
        boolean error = state.status == UiState.Status.ERROR;
        boolean success = state.status == UiState.Status.SUCCESS;

        loadingView.setVisibility(loading ? View.VISIBLE : View.GONE);
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        errorView.setVisibility(error ? View.VISIBLE : View.GONE);
        recyclerView.setVisibility(success ? View.VISIBLE : View.GONE);

        if (success) {
            adapter.submitList(state.data);
        } else if (error) {
            errorMessageView.setText(state.message);
        } else if (empty) {
            // 搜索无结果与「暂无数据」区分展示，避免用户以为列表加载坏了
            if (activeQuery.isEmpty()) {
                emptyTitleView.setText(R.string.state_empty_title);
                emptyDescView.setText(R.string.state_empty_desc);
            } else {
                emptyTitleView.setText(getString(R.string.search_empty_title, activeQuery));
                emptyDescView.setText(R.string.search_empty_desc);
            }
        }
    }

    @Override
    public void onMovieClick(Movie movie) {
        startActivity(MovieDetailActivity.createIntent(this, movie.getId(), movie.getTitle()));
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_main, menu);
        // 示例数据场景切换只在调试包里出现，正式包不暴露
        if (!BuildConfig.DEBUG) {
            menu.findItem(R.id.action_mock_success).setVisible(false);
            menu.findItem(R.id.action_mock_empty).setVisible(false);
            menu.findItem(R.id.action_mock_error).setVisible(false);
        }
        setupSearch(menu.findItem(R.id.action_search));
        return true;
    }

    /** 搜索框接线：输入防抖交给 ViewModel，提交立即搜，收起恢复热门列表。 */
    private void setupSearch(MenuItem searchItem) {
        androidx.appcompat.widget.SearchView searchView =
                (androidx.appcompat.widget.SearchView) searchItem.getActionView();
        if (searchView == null) {
            return;
        }
        searchView.setQueryHint(getString(R.string.search_hint));
        searchView.setOnQueryTextListener(new androidx.appcompat.widget.SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextChange(String newText) {
                viewModel.onQueryChanged(newText);
                return true;
            }

            @Override
            public boolean onQueryTextSubmit(String query) {
                viewModel.searchNow(query);
                // 收起键盘，让结果立即可见
                searchView.clearFocus();
                return true;
            }
        });
        searchItem.setOnActionExpandListener(new MenuItem.OnActionExpandListener() {
            @Override
            public boolean onMenuItemActionExpand(@NonNull MenuItem item) {
                return true;
            }

            @Override
            public boolean onMenuItemActionCollapse(@NonNull MenuItem item) {
                // 退出搜索恢复热门列表（若之前搜过）
                if (!activeQuery.isEmpty()) {
                    viewModel.loadPopularMovies();
                }
                return true;
            }
        });
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == R.id.action_watchlist) {
            startActivity(WatchlistActivity.createIntent(this));
            return true;
        }
        if (itemId == R.id.action_mock_success) {
            switchMockScenario(MockScenario.Mode.SUCCESS, R.string.toast_mock_success);
            return true;
        }
        if (itemId == R.id.action_mock_empty) {
            switchMockScenario(MockScenario.Mode.EMPTY, R.string.toast_mock_empty);
            return true;
        }
        if (itemId == R.id.action_mock_error) {
            switchMockScenario(MockScenario.Mode.ERROR, R.string.toast_mock_error);
            return true;
        }
        if (itemId == R.id.action_refresh) {
            viewModel.loadPopularMovies();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void switchMockScenario(MockScenario.Mode mode, int toastRes) {
        MockScenario.set(mode);
        viewModel.loadPopularMovies();
        Toast.makeText(this, toastRes, Toast.LENGTH_SHORT).show();
    }
}

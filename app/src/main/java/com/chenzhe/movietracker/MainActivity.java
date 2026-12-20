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
    private com.google.android.material.tabs.TabLayout tabs;
    private androidx.swiperefreshlayout.widget.SwipeRefreshLayout swipeRefresh;

    /** 类型筛选：chip 组 + 当前选中 id（0=全部），纯内存过滤不重新请求。 */
    private com.google.android.material.chip.ChipGroup genreChips;
    private android.view.View genreChipScroll;
    private int genreFilter = 0;

    /** 首页「最近热映」横滑区。 */
    private View hotSection;
    private com.chenzhe.movietracker.ui.list.PosterRowAdapter hotAdapter;
    private List<Movie> hotData = java.util.Collections.emptyList();

    /** 当前搜索词（与 ViewModel 同步），只用于渲染空结果文案。 */
    private String activeQuery = "";

    /** 底部模块导航：0=首页 1=搜索。看单是独立页面，不占本页视图。 */
    private com.google.android.material.bottomnavigation.BottomNavigationView bottomNav;
    private View viewHome;
    private View viewSearch;
    private androidx.appcompat.widget.SearchView searchView;
    private RecyclerView searchRecyclerView;
    private MovieAdapter searchAdapter;
    private TextView searchHintView;
    private int mode = 0;

    /** 接口回传的完整列表；页签只做本地排序/筛选，不重新请求。 */
    private List<Movie> rawList = java.util.Collections.emptyList();
    private int currentTab = 0;
    private boolean listReady = false;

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
        tabs = findViewById(R.id.tabs_category);
        genreChips = findViewById(R.id.chipgroup_genre);
        genreChipScroll = findViewById(R.id.scroll_genre_chips);
        hotSection = findViewById(R.id.section_hot);

        buildGenreChips();

        hotAdapter = new com.chenzhe.movietracker.ui.list.PosterRowAdapter(this::onMovieClick);
        androidx.recyclerview.widget.RecyclerView hotRecycler = findViewById(R.id.recycler_hot);
        hotRecycler.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(
                this, androidx.recyclerview.widget.LinearLayoutManager.HORIZONTAL, false));
        hotRecycler.setAdapter(hotAdapter);

        // ===== 搜索模块 + 底部导航 =====
        viewHome = findViewById(R.id.view_home);
        viewSearch = findViewById(R.id.view_search);
        searchRecyclerView = findViewById(R.id.recycler_search);
        searchHintView = findViewById(R.id.text_search_hint);
        searchView = findViewById(R.id.search_view);
        searchAdapter = new MovieAdapter(this);
        searchRecyclerView.setLayoutManager(new GridLayoutManager(this, 2));
        searchRecyclerView.setAdapter(searchAdapter);
        searchView.setOnQueryTextListener(new androidx.appcompat.widget.SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextChange(String newText) {
                viewModel.onQueryChanged(newText);
                return true;
            }

            @Override
            public boolean onQueryTextSubmit(String query) {
                viewModel.searchNow(query);
                searchView.clearFocus();
                return true;
            }
        });
        bottomNav = findViewById(R.id.bottom_nav);
        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_search) {
                showSearch();
                return true;
            }
            if (id == R.id.nav_watchlist) {
                // 返回 false：看单跳独立页面，底部选中态不动
                startActivity(WatchlistActivity.createIntent(this));
                return false;
            }
            showHome();
            return true;
        });

        // 下拉刷新：只在列表已有内容时可拉，避免空态误触
        swipeRefresh = findViewById(R.id.swipe_refresh);
        swipeRefresh.setColorSchemeColors(
                androidx.core.content.ContextCompat.getColor(this, R.color.brand_primary));
        swipeRefresh.setEnabled(false);
        swipeRefresh.setOnRefreshListener(() -> {
            if (activeQuery.isEmpty()) {
                loadBrowse();
            } else {
                viewModel.searchNow(activeQuery);
            }
        });
        tabs.addOnTabSelectedListener(new com.google.android.material.tabs.TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(com.google.android.material.tabs.TabLayout.Tab tab) {
                currentTab = tab.getPosition();
                if (listReady) {
                    renderList();
                }
            }

            @Override
            public void onTabUnselected(com.google.android.material.tabs.TabLayout.Tab tab) {
            }

            @Override
            public void onTabReselected(com.google.android.material.tabs.TabLayout.Tab tab) {
                recyclerView.smoothScrollToPosition(0);
            }
        });

        adapter = new MovieAdapter(this);
        recyclerView.setLayoutManager(new GridLayoutManager(this, 2));
        recyclerView.setAdapter(adapter);
        recyclerView.setHasFixedSize(true);

        // 看单变化实时反映到卡片角标(Room LiveData 自动推)
        com.chenzhe.movietracker.data.repository.WatchlistRepository.get(this)
                .observeWatchedIds().observe(this, ids -> {
            adapter.setWatchedIds(ids);
            searchAdapter.setWatchedIds(ids);
        });

        findViewById(R.id.button_retry).setOnClickListener(v -> {
            // 错误重试保持当前语境：搜索态重搜，热门态重载
            if (activeQuery.isEmpty()) {
                loadBrowse();
            } else {
                viewModel.searchNow(activeQuery);
            }
        });

        // 提示条两种来源：未配置 Key（示例数据）/ 断网降级（离线缓存），复用同一条
        keylessMode = !ApiConfig.hasApiKey();
        // mock 数据没有 genre_ids，示例模式下筛选条没有意义，直接收起
        if (keylessMode) {
            genreChipScroll.setVisibility(View.GONE);
        }

        viewModel = new ViewModelProvider(this).get(MovieListViewModel.class);
        viewModel.getState().observe(this, this::render);
        viewModel.getOfflineHint().observe(this, offline -> {
            offlineData = offline != null && offline;
            renderNotice();
        });
        viewModel.getNowPlaying().observe(this, movies -> {
            hotData = movies == null ? java.util.Collections.emptyList() : movies;
            if (listReady) {
                renderList();
            }
        });
        renderNotice();
        viewModel.getActiveQuery().observe(this, query -> {
            activeQuery = query == null ? "" : query;
            // 旋转后本观察器晚于状态观察器就绪：空态文案要按恢复的搜索词重算一次
            render(viewModel.getState().getValue());
        });

        // 首次进入才发起请求；旋转屏幕后 ViewModel 里已有状态，直接复用
        if (viewModel.getState().getValue() == null) {
            loadBrowse();
        }
    }

    /** 浏览态的统一加载入口：主列表 + 热映区一起刷。 */
    private void loadBrowse() {
        viewModel.loadPopularMovies();
        viewModel.loadNowPlaying();
    }

    /** 切到搜索模块：独立结果网格，不碰首页的页签/筛选状态。 */
    private void showSearch() {
        mode = 1;
        viewHome.setVisibility(View.GONE);
        viewSearch.setVisibility(View.VISIBLE);
        render(viewModel.getState().getValue());
    }

    /** 回到首页：若离开时还挂着搜索词，恢复热门列表。 */
    private void showHome() {
        mode = 0;
        viewSearch.setVisibility(View.GONE);
        viewHome.setVisibility(View.VISIBLE);
        if (!activeQuery.isEmpty()) {
            searchView.setQuery("", false);
            loadBrowse();
        }
        render(viewModel.getState().getValue());
    }

    /** 搜索页渲染：结果进独立网格；加载/空/错误都用提示文字承载。 */
    private void renderSearch(UiState<List<Movie>> state) {
        if (state == null) {
            return;
        }
        if (activeQuery.isEmpty() && state.status != UiState.Status.ERROR) {
            // 还没输入（或刚清空）：只展示引导语
            searchRecyclerView.setVisibility(View.GONE);
            searchHintView.setText(R.string.search_page_hint);
            searchHintView.setVisibility(View.VISIBLE);
            return;
        }
        if (state.status == UiState.Status.LOADING) {
            searchRecyclerView.setVisibility(View.GONE);
            searchHintView.setText(R.string.search_page_loading);
            searchHintView.setVisibility(View.VISIBLE);
        } else if (state.status == UiState.Status.SUCCESS
                && state.data != null && !state.data.isEmpty()) {
            searchHintView.setVisibility(View.GONE);
            searchRecyclerView.setVisibility(View.VISIBLE);
            searchAdapter.submitList(state.data);
        } else if (state.status == UiState.Status.EMPTY) {
            searchRecyclerView.setVisibility(View.GONE);
            searchHintView.setText(getString(R.string.search_empty_title, activeQuery));
            searchHintView.setVisibility(View.VISIBLE);
        } else if (state.status == UiState.Status.ERROR) {
            searchRecyclerView.setVisibility(View.GONE);
            searchHintView.setText(state.message);
            searchHintView.setVisibility(View.VISIBLE);
        }
    }

    /** 类型筛选 chip：「全部」+ 常见 TMDb 类型，单选。 */
    private void buildGenreChips() {
        int[] genreIds = {0, 28, 12, 16, 35, 80, 18, 27, 9648, 10749, 878, 53};
        for (int genreId : genreIds) {
            com.google.android.material.chip.Chip chip =
                    new com.google.android.material.chip.Chip(this);
            chip.setCheckable(true);
            chip.setCloseIconVisible(false);
            chip.setText(genreId == 0
                    ? getString(R.string.genre_all)
                    : com.chenzhe.movietracker.domain.stats.GenreNames.nameOf(genreId));
            chip.setId(View.generateViewId());
            chip.setTag(genreId);
            genreChips.addView(chip);
            if (genreId == 0) {
                chip.setChecked(true);
            }
        }
        genreChips.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) {
                return;
            }
            com.google.android.material.chip.Chip checked = group.findViewById(checkedIds.get(0));
            genreFilter = (Integer) checked.getTag();
            renderList();
        });
    }
    /** 把状态渲染成界面：同一时刻只显示一种状态视图。 */
    private void render(UiState<List<Movie>> state) {
        if (state == null) {
            return;
        }
        if (mode == 1) {
            renderSearch(state);
            return;
        }
        boolean hadList = listReady;
        boolean loading = state.status == UiState.Status.LOADING;
        boolean empty = state.status == UiState.Status.EMPTY;
        boolean error = state.status == UiState.Status.ERROR;
        boolean success = state.status == UiState.Status.SUCCESS;

        listReady = success && state.data != null && !state.data.isEmpty();
        // 有旧数据时下拉刷新不清空列表：大转圈收起、让位给顶部刷新指示器
        loadingView.setVisibility(loading && !hadList ? View.VISIBLE : View.GONE);
        errorView.setVisibility(error ? View.VISIBLE : View.GONE);
        swipeRefresh.setEnabled(listReady);
        swipeRefresh.setRefreshing(loading && hadList);

        if (loading) {
            // 重新加载时先收起旧列表，避免加载圈叠在残影上
            if (!hadList) {
                recyclerView.setVisibility(View.GONE);
            }
            emptyView.setVisibility(View.GONE);
        }
        if (success) {
            rawList = state.data;
            emptyView.setVisibility(View.GONE);
            renderList();
        } else if (error) {
            listReady = false;
            recyclerView.setVisibility(View.GONE);
            tabs.setVisibility(View.GONE);
            hotSection.setVisibility(View.GONE);
            errorMessageView.setText(state.message);
        } else if (empty) {
            listReady = false;
            recyclerView.setVisibility(View.GONE);
            emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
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

    /**
     * 按「类型筛选 → 当前页签」渲染列表：热门=原序（TMDb popularity），高分=评分降序，
     * 待映=上映日期在今天之后、按日期升序。纯内存操作，不触发网络。
     * 搜索态不受类型筛选影响（结果以关键词为准）；热映区只在热门页、非搜索态出现。
     */
    private void renderList() {
        boolean searching = !activeQuery.isEmpty();
        tabs.setVisibility(searching ? View.GONE : View.VISIBLE);
        genreChipScroll.setVisibility(!searching && !keylessMode ? View.VISIBLE : View.GONE);
        // 热映区与网格同样受类型筛选约束，避免「选了动作、热映区还出喜剧」的割裂感
        List<Movie> hot = hotData;
        if (!searching && genreFilter != 0) {
            List<Movie> hotFiltered = new java.util.ArrayList<>();
            for (Movie m : hotData) {
                List<Integer> genres = m.getGenreIds();
                if (genres != null && genres.contains(genreFilter)) {
                    hotFiltered.add(m);
                }
            }
            hot = hotFiltered;
        }
        boolean hotVisible = !searching && currentTab == 0 && !hot.isEmpty();
        hotSection.setVisibility(hotVisible ? View.VISIBLE : View.GONE);
        if (hotVisible) {
            hotAdapter.submitList(hot);
        }

        // 类型筛选（chip 单选，0=全部）：先过滤，再走页签逻辑
        List<Movie> base = rawList;
        if (!searching && genreFilter != 0) {
            List<Movie> filtered = new java.util.ArrayList<>();
            for (Movie m : base) {
                List<Integer> genres = m.getGenreIds();
                if (genres != null && genres.contains(genreFilter)) {
                    filtered.add(m);
                }
            }
            base = filtered;
        }

        List<Movie> shown;
        if (searching || currentTab == 0) {
            shown = base;
        } else if (currentTab == 1) {
            shown = new java.util.ArrayList<>(base);
            java.util.Collections.sort(shown, (a, b) ->
                    Double.compare(b.getVoteAverage(), a.getVoteAverage()));
        } else {
            String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                    .format(new java.util.Date());
            shown = new java.util.ArrayList<>();
            for (Movie m : base) {
                String date = m.getReleaseDate();
                if (date != null && date.length() == 10 && date.compareTo(today) > 0) {
                    shown.add(m);
                }
            }
            java.util.Collections.sort(shown, (a, b) -> a.getReleaseDate().compareTo(b.getReleaseDate()));
        }

        // 待映 / 类型筛选筛空：给一句人话，而不是空白网格
        if (shown.isEmpty() && (currentTab == 2 || (!searching && genreFilter != 0))) {
            recyclerView.setVisibility(View.GONE);
            emptyView.setVisibility(View.VISIBLE);
            if (currentTab == 2) {
                emptyTitleView.setText(R.string.tab_empty_upcoming_title);
                emptyDescView.setText(R.string.tab_empty_upcoming_desc);
            } else {
                emptyTitleView.setText(R.string.genre_empty_title);
                emptyDescView.setText(R.string.genre_empty_desc);
            }
            return;
        }
        emptyView.setVisibility(View.GONE);
        recyclerView.setVisibility(View.VISIBLE);
        adapter.submitList(shown);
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
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int itemId = item.getItemId();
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
            loadBrowse();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void switchMockScenario(MockScenario.Mode mode, int toastRes) {
        MockScenario.set(mode);
        loadBrowse();
        Toast.makeText(this, toastRes, Toast.LENGTH_SHORT).show();
    }
}

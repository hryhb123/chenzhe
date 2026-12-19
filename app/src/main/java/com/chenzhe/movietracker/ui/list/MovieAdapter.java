package com.chenzhe.movietracker.ui.list;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.chenzhe.movietracker.R;
import com.chenzhe.movietracker.data.model.Movie;
import com.chenzhe.movietracker.util.ImageLoader;
import com.chenzhe.movietracker.util.PosterUrls;

import java.util.Locale;
import java.util.Objects;

/**
 * 影视列表适配器（2 列网格：海报 + 标题 + 年份/评分）。
 * <p>
 * 继承 {@link ListAdapter}，用 DiffUtil 做最小化刷新，避免 notifyDataSetChanged 造成
 * 整屏重绘与图片闪烁；海报统一交给 {@link ImageLoader} 加载（占位 / 错误图、磁盘缓存、
 * 生命周期绑定都在那里处理）。
 */
public class MovieAdapter extends ListAdapter<Movie, MovieAdapter.MovieViewHolder> {

    public interface OnMovieClickListener {
        void onMovieClick(Movie movie);
    }

    private static final DiffUtil.ItemCallback<Movie> DIFF_CALLBACK =
            new DiffUtil.ItemCallback<Movie>() {
                @Override
                public boolean areItemsTheSame(@NonNull Movie oldItem, @NonNull Movie newItem) {
                    return oldItem.getId() == newItem.getId();
                }

                @Override
                public boolean areContentsTheSame(@NonNull Movie oldItem, @NonNull Movie newItem) {
                    return oldItem.getId() == newItem.getId()
                            && oldItem.getVoteAverage() == newItem.getVoteAverage()
                            && Objects.equals(oldItem.getTitle(), newItem.getTitle())
                            && Objects.equals(oldItem.getPosterPath(), newItem.getPosterPath())
                            && Objects.equals(oldItem.getReleaseDate(), newItem.getReleaseDate());
                }
            };

    private final OnMovieClickListener listener;

    /** 已在看单里的影片 id 集合,驱动卡片右上角「在看单」角标。 */
    private java.util.Set<Integer> watchedIds = java.util.Collections.emptySet();

    public MovieAdapter(OnMovieClickListener listener) {
        super(DIFF_CALLBACK);
        this.listener = listener;
    }

    /** 看单变化时整体刷一次:集合很小,notifyDataSetChanged 足够便宜。 */
    public void setWatchedIds(java.util.Set<Integer> ids) {
        java.util.Set<Integer> next = ids == null ? java.util.Collections.emptySet() : ids;
        if (next.equals(watchedIds)) {
            return;
        }
        watchedIds = next;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public MovieViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View itemView = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_movie, parent, false);
        return new MovieViewHolder(itemView);
    }

    @Override
    public void onBindViewHolder(@NonNull MovieViewHolder holder, int position) {
        Movie movie = getItem(position);
        holder.bind(movie, watchedIds.contains(movie.getId()));
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onMovieClick(movie);
            }
        });
    }

    /**
     * 让 Glide 取消这个 ViewHolder 上还没完成的图片请求。
     * <p>
     * ListAdapter 在 setHasStableIds(false) 下复用 ViewHolder 时，Glide 会自动取消旧请求；
     * 这里额外在回收时清一次，避免列表突然清空 / 页面退出时仍有请求在飞。
     */
    @Override
    public void onViewRecycled(@NonNull MovieViewHolder holder) {
        super.onViewRecycled(holder);
        holder.release();
    }

    static class MovieViewHolder extends RecyclerView.ViewHolder {

        private final ImageView posterView;
        private final ImageView posterPlaceholderView;
        private final TextView ratingBadgeView;
        private final TextView watchlistFlagView;
        private final TextView titleView;
        private final TextView metaView;

        MovieViewHolder(@NonNull View itemView) {
            super(itemView);
            posterView = itemView.findViewById(R.id.image_poster);
            posterPlaceholderView = itemView.findViewById(R.id.image_poster_placeholder);
            ratingBadgeView = itemView.findViewById(R.id.text_rating_badge);
            watchlistFlagView = itemView.findViewById(R.id.text_watchlist_flag);
            titleView = itemView.findViewById(R.id.text_title);
            metaView = itemView.findViewById(R.id.text_meta);
        }

        void bind(Movie movie, boolean inWatchlist) {
            titleView.setText(movie.getTitle());
            watchlistFlagView.setVisibility(inWatchlist ? View.VISIBLE : View.GONE);

            double vote = movie.getVoteAverage();
            if (vote > 0) {
                ratingBadgeView.setVisibility(View.VISIBLE);
                ratingBadgeView.setText(String.format(Locale.CHINA, "★ %.1f", vote));
            } else {
                ratingBadgeView.setVisibility(View.GONE);
            }

            metaView.setText(buildMeta(movie));

            String posterUrl = PosterUrls.poster(movie.getPosterPath());
            // 示例数据没有海报路径：直接显示居中的电影图标覆盖层
            posterPlaceholderView.setVisibility(posterUrl == null ? View.VISIBLE : View.GONE);
            ImageLoader.load(posterView, posterUrl);
        }

        /** 「2026 · 科幻/冒险」：年份在前，类型最多取两个，都没有时退化为「未知」。 */
        private String buildMeta(Movie movie) {
            String year = movie.getReleaseYear();
            String genres = joinGenres(movie.getGenreIds());
            if (year.isEmpty() && genres.isEmpty()) {
                return itemView.getContext().getString(R.string.movie_year_unknown);
            }
            if (genres.isEmpty()) {
                return year;
            }
            if (year.isEmpty()) {
                return genres;
            }
            return year + " · " + genres;
        }

        private String joinGenres(java.util.List<Integer> genreIds) {
            if (genreIds == null || genreIds.isEmpty()) {
                return "";
            }
            StringBuilder builder = new StringBuilder();
            int added = 0;
            for (Integer id : genreIds) {
                if (id == null || added >= 2) {
                    continue;
                }
                String name = com.chenzhe.movietracker.domain.stats.GenreNames.nameOf(id);
                if (name == null) {
                    continue;   // 未识别 id 跳过
                }
                if (builder.length() > 0) {
                    builder.append('/');
                }
                builder.append(name);
                added++;
            }
            return builder.toString();
        }

        /** 回收时释放强制转换的图片引用，减少内存占用。 */
        void release() {
            ImageLoader.clear(posterView);
        }
    }
}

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

    public MovieAdapter(OnMovieClickListener listener) {
        super(DIFF_CALLBACK);
        this.listener = listener;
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
        holder.bind(movie);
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
        private final TextView titleView;
        private final TextView metaView;

        MovieViewHolder(@NonNull View itemView) {
            super(itemView);
            posterView = itemView.findViewById(R.id.image_poster);
            posterPlaceholderView = itemView.findViewById(R.id.image_poster_placeholder);
            titleView = itemView.findViewById(R.id.text_title);
            metaView = itemView.findViewById(R.id.text_meta);
        }

        void bind(Movie movie) {
            titleView.setText(movie.getTitle());

            String year = movie.getReleaseYear().isEmpty()
                    ? itemView.getContext().getString(R.string.movie_year_unknown)
                    : movie.getReleaseYear();
            String rating = movie.getVoteAverage() > 0
                    ? String.format(Locale.CHINA, "★ %.1f", movie.getVoteAverage())
                    : "★ --";
            metaView.setText(String.format(Locale.CHINA, "%s · %s", year, rating));

            String posterUrl = PosterUrls.poster(movie.getPosterPath());
            // 示例数据没有海报路径：直接显示居中的电影图标覆盖层
            posterPlaceholderView.setVisibility(posterUrl == null ? View.VISIBLE : View.GONE);
            ImageLoader.load(posterView, posterUrl);
        }

        /** 回收时释放强制转换的图片引用，减少内存占用。 */
        void release() {
            ImageLoader.clear(posterView);
        }
    }
}
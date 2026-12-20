package com.chenzhe.movietracker.ui.list;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.chenzhe.movietracker.R;
import com.chenzhe.movietracker.data.model.Movie;
import com.chenzhe.movietracker.util.ImageLoader;
import com.chenzhe.movietracker.util.PosterUrls;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 横滑海报行适配器：首页「最近热映」与详情页「相似电影」共用。
 * <p>
 * 比 {@link MovieAdapter} 精简：区块数据一次性给出、变化频率低，
 * 不做 DiffUtil，直接整表替换；卡片只保留海报 + 评分角标 + 标题。
 */
public class PosterRowAdapter extends RecyclerView.Adapter<PosterRowAdapter.RowViewHolder> {

    public interface OnMovieClickListener {
        void onMovieClick(Movie movie);
    }

    private final List<Movie> items = new ArrayList<>();
    private final OnMovieClickListener listener;

    public PosterRowAdapter(OnMovieClickListener listener) {
        this.listener = listener;
    }

    public void submitList(List<Movie> movies) {
        items.clear();
        if (movies != null) {
            items.addAll(movies);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public RowViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View itemView = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_movie_compact, parent, false);
        return new RowViewHolder(itemView);
    }

    @Override
    public void onBindViewHolder(@NonNull RowViewHolder holder, int position) {
        Movie movie = items.get(position);
        holder.bind(movie);
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onMovieClick(movie);
            }
        });
    }

    @Override
    public void onViewRecycled(@NonNull RowViewHolder holder) {
        super.onViewRecycled(holder);
        ImageLoader.clear(holder.posterView);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class RowViewHolder extends RecyclerView.ViewHolder {

        final ImageView posterView;
        private final ImageView placeholderView;
        private final TextView ratingBadgeView;
        private final TextView titleView;

        RowViewHolder(@NonNull View itemView) {
            super(itemView);
            posterView = itemView.findViewById(R.id.image_poster);
            placeholderView = itemView.findViewById(R.id.image_poster_placeholder);
            ratingBadgeView = itemView.findViewById(R.id.text_rating_badge);
            titleView = itemView.findViewById(R.id.text_title);
        }

        void bind(Movie movie) {
            titleView.setText(movie.getTitle());
            double vote = movie.getVoteAverage();
            if (vote > 0) {
                ratingBadgeView.setVisibility(View.VISIBLE);
                ratingBadgeView.setText(String.format(Locale.CHINA, "★ %.1f", vote));
            } else {
                ratingBadgeView.setVisibility(View.GONE);
            }
            String posterUrl = PosterUrls.poster(movie.getPosterPath());
            placeholderView.setVisibility(posterUrl == null ? View.VISIBLE : View.GONE);
            ImageLoader.load(posterView, posterUrl);
        }
    }
}

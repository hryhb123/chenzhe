package com.chenzhe.movietracker.data.remote;

import com.chenzhe.movietracker.data.model.MovieDetail;
import com.chenzhe.movietracker.data.model.MovieListResponse;

import retrofit2.Call;
import retrofit2.http.GET;
import retrofit2.http.Path;
import retrofit2.http.Query;

/**
 * TMDb v3 接口定义（Retrofit 动态代理生成实现）。
 * <p>
 * 声明本课设用到的五个接口：
 * <ul>
 *     <li>{@code GET /movie/popular}：热门影视列表（分页）</li>
 *     <li>{@code GET /movie/{movie_id}}：影视详情</li>
 *     <li>{@code GET /search/movie}：按关键词搜索影视（分页）</li>
 *     <li>{@code GET /movie/now_playing}：正在热映（首页横滑区）</li>
 *     <li>{@code GET /movie/{movie_id}/similar}：相似电影（详情页推荐区）</li>
 * </ul>
 * 返回 {@link Call} 而不是响应体，便于在 ViewModel 销毁时取消请求，避免回调泄漏。
 */
public interface TMDbApi {

    @GET("movie/popular")
    Call<MovieListResponse> getPopularMovies(
            @Query("api_key") String apiKey,
            @Query("language") String language,
            @Query("page") int page);

    @GET("search/movie")
    Call<MovieListResponse> searchMovies(
            @Query("api_key") String apiKey,
            @Query("language") String language,
            @Query("query") String query,
            @Query("page") int page);

    @GET("movie/{movie_id}")
    Call<MovieDetail> getMovieDetail(
            @Path("movie_id") int movieId,
            @Query("api_key") String apiKey,
            @Query("language") String language);

    /** 正在热映（院线在映片单），驱动首页「最近热映」横滑区。 */
    @GET("movie/now_playing")
    Call<MovieListResponse> getNowPlaying(
            @Query("api_key") String apiKey,
            @Query("language") String language,
            @Query("page") int page);

    /** 相似电影，驱动详情页「相似推荐」横滑区。 */
    @GET("movie/{movie_id}/similar")
    Call<MovieListResponse> getSimilarMovies(
            @Path("movie_id") int movieId,
            @Query("api_key") String apiKey,
            @Query("language") String language,
            @Query("page") int page);
}

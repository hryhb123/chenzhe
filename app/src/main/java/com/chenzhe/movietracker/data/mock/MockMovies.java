package com.chenzhe.movietracker.data.mock;

import com.chenzhe.movietracker.data.model.Genre;
import com.chenzhe.movietracker.data.model.Movie;
import com.chenzhe.movietracker.data.model.MovieDetail;
import com.chenzhe.movietracker.domain.stats.GenreNames;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 内置示例数据：在拿不到网络与缓存（未配置 TMDb Key / 断网且无缓存）时兜底，
 * 保证「列表 → 详情 → 看单」链路随时可演示。
 * <p>
 * 数据字段与真实接口完全一致（同样的 Movie / MovieDetail 模型），genre_ids 也
 * 按 TMDb 编号填充，首页分类筛选与统计模块在 mock 模式下同样可用；
 * 海报地址刻意留空，由 Glide 显示占位图，避免示例数据误发起网络请求。
 */
public final class MockMovies {

    private static final List<Movie> POPULAR = buildPopular();

    private MockMovies() {
    }

    public static List<Movie> popular() {
        return POPULAR;
    }

    /** 首页「最近热映」横滑区：取片单里 2024 年及以后的作品，热度靠前。 */
    public static List<Movie> nowPlaying() {
        List<Movie> recent = new ArrayList<>();
        for (Movie movie : POPULAR) {
            String year = movie.getReleaseYear();
            if (year.compareTo("2024") >= 0) {
                recent.add(movie);
            }
        }
        if (recent.size() < 6) {
            recent.addAll(POPULAR);
        }
        return Collections.unmodifiableList(recent);
    }

    /** 相似推荐：同类型优先、按共同类型数降序，不足再补高分片，最多 12 部。 */
    public static List<Movie> similar(int movieId) {
        Movie source = find(movieId);
        List<Movie> scored = new ArrayList<>();
        for (Movie candidate : POPULAR) {
            if (candidate.getId() == source.getId()) {
                continue;
            }
            scored.add(candidate);
        }
        final Movie src = source;
        Collections.sort(scored, (a, b) -> {
            int share = Math.min(sharedGenres(src, a), sharedGenres(src, b));
            if (sharedGenres(src, a) != sharedGenres(src, b)) {
                return Integer.compare(sharedGenres(src, b), sharedGenres(src, a));
            }
            return Double.compare(b.getVoteAverage(), a.getVoteAverage());
        });
        return Collections.unmodifiableList(
                scored.subList(0, Math.min(12, scored.size())));
    }

    private static int sharedGenres(Movie a, Movie b) {
        if (a.getGenreIds() == null || b.getGenreIds() == null) {
            return 0;
        }
        int shared = 0;
        for (Integer id : a.getGenreIds()) {
            if (b.getGenreIds().contains(id)) {
                shared++;
            }
        }
        return shared;
    }

    public static MovieDetail detail(int movieId) {
        Movie movie = find(movieId);
        List<Genre> genres = new ArrayList<>();
        if (movie.getGenreIds() != null) {
            for (Integer id : movie.getGenreIds()) {
                String name = GenreNames.nameOf(id);
                if (name != null) {
                    genres.add(new Genre(name));
                }
            }
        }
        int runtime = 92 + Math.abs(movieId % 8) * 14;   // 92~200 分钟，稳定可复现
        return new MovieDetail(
                movie.getId(),
                movie.getTitle(),
                movie.getPosterPath(),
                movie.getPosterPath(),
                movie.getReleaseDate(),
                runtime,
                movie.getVoteAverage(),
                1200 + Math.abs(movieId % 9000),
                "示例数据 · 仅用于验证页面链路",
                movie.getOverview() + "\n\n（以上为本地示例数据，联网后将展示真实资料。）",
                genres);
    }

    private static Movie find(int movieId) {
        for (Movie movie : POPULAR) {
            if (movie.getId() == movieId) {
                return movie;
            }
        }
        return POPULAR.get(0);
    }

    private static Movie movie(int id, String title, String date, double score,
                               List<Integer> genres, String overview) {
        Movie m = new Movie(id, title, null, date, score, overview);
        m.setGenreIds(genres);
        return m;
    }

    private static List<Integer> g(int... ids) {
        List<Integer> list = new ArrayList<>();
        for (int id : ids) {
            list.add(id);
        }
        return list;
    }

    private static List<Movie> buildPopular() {
        List<Movie> list = new ArrayList<>();
        // ---- 院线热映(2025-2026) ----
        list.add(movie(1003596, "复仇者联盟5：末日降临", "2026-12-15", 6.7,
                g(878, 28, 12), "来自三个截然不同宇宙的英雄被命运推向生死对决，漫威多元宇宙传奇翻开全新篇章。"));
        list.add(movie(1170608, "沙丘3", "2026-12-15", 7.3,
                g(878, 12), "保罗·厄崔迪夺取帝国统治权二十年后成为冷酷皇帝，旧盟友回归与新背叛将他拖入更深阴谋。"));
        list.add(movie(969681, "蜘蛛侠：崭新之日", "2026-07-29", 8.4,
                g(878, 28, 12), "在一个无人记得彼得·帕克的世界里，蜘蛛侠独自守护城市，也要阻止隐形反派威胁所爱之人。"));
        list.add(movie(1300968, "饥饿游戏：收获日出", "2026-11-18", 7.6,
                g(878, 28, 12), "正传前24年，第十二区少年海梅娜·阿本纳入选第二届四分之一世纪赛，参赛人数翻倍。"));
        list.add(movie(1368337, "奥德赛", "2026-07-15", 8.0,
                g(12, 28, 14), "特洛伊战争结束，伊萨卡国王奥德修斯率部踏上漫长归乡之旅，历经重重磨难与恐怖威胁。"));
        list.add(movie(1400940, "泥面人", "2026-10-19", 7.7,
                g(27, 53, 878), "好莱坞新星马特·哈根遭犯罪头目毁容后接受先进治疗，却意外陷入疯狂，走上复仇之路。"));
        list.add(movie(1389765, "蝙蝠侠：骑士陨落 第二部", "2026-12-15", 7.9,
                g(16, 28, 12), "布鲁斯·韦恩遭贝恩重创瘫痪，让-保罗·瓦利接替蝙蝠侠之名，行事却愈发暴力。"));
        list.add(movie(1623160, "以他人之名", "2026-12-11", 7.9,
                g(9648, 53, 80), "一名男子走进警局自首，却很快揭露一场更大的阴谋，众人卷入离奇谋杀案的诡谲游戏。"));
        list.add(movie(1584720, "雷公侠8：赊账风波", "2026-12-11", 5.4,
                g(35), "茶室老板雷公侠为讨回赊账闹出连环笑话，荒诞日常再度升级。"));
        list.add(movie(687163, "挽救计划", "2026-03-15", 8.6,
                g(878, 12, 35), "太阳正在被吞噬，中学教师格雷格踏上太空不归路，意外结识外星工程师，成为两个文明最后的救命稻草。"));
        list.add(movie(1423191, "生化危机：爆发夜", "2026-09-16", 7.5,
                g(27, 878, 12), "医疗速递员布莱恩奔赴浣熊市，意外深陷全城失控的病毒浩劫，异变怪物横行的末日绝境中突出求生。"));
        list.add(movie(940009, "雷·古恩：黑暗星城", "2026-12-02", 7.9,
                g(16, 878, 9648), "复古未来主义都市大都会，私家侦探雷古恩卷入离奇案件，牵扯外星人、谋杀与多媒体明星。"));
        list.add(movie(791523, "荒野丛林", "2026-10-22", 8.3,
                g(16, 14, 12), "普鲁和柯蒂斯误入禁忌魔法森林，要从神秘女子统率的鸦群手中救出被掳走的婴儿弟弟。"));
        list.add(movie(155, "蝙蝠侠：黑暗骑士", "2008-07-16", 8.5,
                g(28, 53, 80), "蝙蝠侠与戈登警长、检察官登特合力清除哥谭犯罪，却被小丑拖入英雄与私刑的界限考验。"));
        list.add(movie(1562642, "鬼影战士", "2026-11-04", 8.3,
                g(28, 53), "前特种部队士兵亨利隐姓埋名，当外国企业强占当地居民土地时，他被迫再度出手。"));
        list.add(movie(1481600, "龙临喀布尔", "2025-11-20", 6.7,
                g(28, 36, 18, 10752), "匈牙利国防军特种部队争分夺秒撤离本国公民，营救数百名受困者的真实事件改编。"));
        // ---- 近年佳作(2021-2024) ----
        list.add(movie(693134, "沙丘2", "2024-02-27", 8.2,
                g(878, 12), "保罗·厄崔迪与契妮及弗雷曼人结盟复仇，必须在挚爱与已知宇宙命运之间做出抉择。"));
        list.add(movie(872585, "奥本海默", "2023-07-19", 8.1,
                g(18, 36), "物理学家奥本海默主持曼哈顿计划见证首次核爆，战后却因安全听证会身陷政治漩涡。"));
        list.add(movie(269149, "疯狂动物城", "2016-02-11", 8.5,
                g(16, 35, 12), "兔子警官朱迪与狐狸尼克联手，在动物共居的现代都市侦破离奇失踪案。"));
        list.add(movie(76600, "阿凡达：水之道", "2022-12-14", 7.6,
                g(878, 12, 14), "杰克与奈蒂莉组建家庭后，为躲避追杀举家迁往潘多拉星球的海洋部落。"));
        list.add(movie(569094, "蜘蛛侠：纵横宇宙", "2023-05-31", 8.4,
                g(16, 28, 878), "迈尔斯穿越多元宇宙，与不同宇宙的蜘蛛侠相遇，对抗关于命运的抉择。"));
        list.add(movie(346698, "芭比", "2023-07-19", 7.0,
                g(35, 14, 12), "芭比发现现实世界的裂缝，与肯一起踏上前往人类世界的冒险。"));
        list.add(movie(603692, "疾速追杀4", "2023-03-22", 7.7,
                g(28, 53, 80), "约翰·威克为重获自由向高桌会发起最后挑战，在全球与老友和宿敌交锋。"));
        list.add(movie(502356, "超级马力欧兄弟大电影", "2023-04-05", 7.6,
                g(16, 35, 12), "水管工马力欧与弟弟路易吉被卷入蘑菇王国，与碧奇公主并肩对抗库巴。"));
        list.add(movie(315162, "穿靴子的猫2", "2022-12-07", 8.2,
                g(16, 12, 14), "传奇剑客发现九条命只剩一条，踏上寻找许愿星的旅程。"));
        list.add(movie(438631, "沙丘", "2021-09-15", 7.8,
                g(878, 12), "保罗随家族前往沙漠星球厄拉科斯，卷入围绕香料的权利争斗，逐渐发现肩负的命运。"));
        list.add(movie(617126, "神奇四侠：初露锋芒", "2025-07-23", 6.9,
                g(878, 12, 28), "1960年代复古未来主义世界，神奇四侠在英雄使命与家庭羁绊间平衡，抵御吞星者。"));
        list.add(movie(27205, "盗梦空间", "2010-07-15", 8.4,
                g(28, 878, 80), "柯布与同伴在层层递进的梦境中，为财阀继承人植入放弃家族公司的想法，还要直面亡妻梅尔的破坏。"));
        list.add(movie(157336, "星际穿越", "2014-11-04", 8.5,
                g(12, 18, 878), "地球濒临崩溃，前飞行员库珀离开家人率探险队前往银河系之外，寻找人类延续的可能。"));
        list.add(movie(278, "肖申克的救赎", "1994-09-23", 8.7,
                g(18, 80), "银行家杜弗兰含冤入狱，与瑞德建立深厚友谊，在残酷牢狱中始终怀抱对自由的希望。"));
        list.add(movie(771, "小鬼当家", "1990-11-16", 7.5,
                g(35, 10751), "8岁凯文意外独自留在家中，设下重重机关，独自守护家园对抗两个笨贼。"));
        list.add(movie(24428, "复仇者联盟", "2012-04-25", 8.1,
                g(878, 28, 12), "洛基获得宇宙魔方力量，神盾局启动超级英雄招募计划，初代复仇者集结守护地球。"));
        list.add(movie(299534, "复仇者联盟4：终局之战", "2019-04-24", 8.2,
                g(12, 878, 28), "灭霸导致宇宙半数生命消逝，幸存英雄被迫团结展开最后一搏，夺回失去的一切。"));
        list.add(movie(299536, "复仇者联盟3：无限战争", "2018-04-25", 8.2,
                g(12, 28, 878), "随着灭霸即将给宇宙带来毁灭，复仇者联盟及盟友们赌上一切，迎接史无前例的终极对决。"));
        list.add(movie(1137888, "丢失的圣诞礼物", "2026-12-02", 6.5,
                g(10751, 35, 28, 14), "圣诞老人标志性红色礼物袋被心怀怨恨的精灵盗走，他找来淘气名单上的窃贼策划一场意想到的劫案。"));
        list.add(movie(1301248, "两个家庭之间", "2026-12-03", 6.8,
                g(35), "多年前在婚礼混乱中结识的两家人再度卷入鸡飞狗跳的闹剧，旧怨与新秘密被重新揭开。"));
        list.add(movie(1458099, "纽约最后的扒手", "2026-10-16", 7.1,
                g(18, 53, 80), "日渐式微的老派扒手偷走价值不菲的USB设备转卖销赃，招来锱铢必较的犯罪家族。"));
        list.add(movie(1480276, "恶魔继承者", "2026-11-19", 7.3,
                g(27, 53, 9648), "本该年届八十的姑婆突然现身且容貌宛如青年，她的到来让乌依一家接连遭遇怪事。"));
        list.add(movie(1437511, "如何干一票大的", "2026-11-10", 6.7,
                g(28, 80, 53), "别人抢劫东躲西藏，他们直播全网教学；当规则不再公平，谁才是真正的掠夺者？"));
        list.add(movie(1765072, "一切如你所见", "2026-10-16", 8.3,
                g(99), "入狱前94天，硅谷创始人邀请持怀疑态度的摄制组记录一举一动，却演变成持续7年坠入深渊的迷幻之旅。"));
        return Collections.unmodifiableList(list);
    }
}

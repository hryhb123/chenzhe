# 影视追踪 MovieTracker

《Android 开发技术》课程设计项目 —— **影视追踪 App + 桌面小组件**。

- 技术栈：Java + Android 原生（无跨平台框架）
- 包名：`com.chenzhe.movietracker`
- minSdk 26 / targetSdk 37 / compileSdk 37
- 构建：AGP 9.5.0 + Gradle 9.8.2（JDK 17 字节码）

## 当前进度

| 步骤 | 内容 | 状态 |
| --- | --- | --- |
| 1 | 工程骨架 + 依赖锁定 + 首页占位（可编译运行） | ✅ |
| 2 | 接入 TMDb：网络层 + 影视列表页 + 详情页（MVVM） | ✅ |
| 3 | Room 数据库 + 我的看单 + 评分 | ✅ |
| 4 | Glide 统一图片入口 + 磁盘缓存 + 断网可显示缓存海报 | ✅ |
| 5 | 上映提醒：Room 提醒表 + WorkManager 周期任务 + 通知 + 权限降级 | ✅ |
| 6 | 搜索 / 桌面小组件 | ✅ |
| 7 | 开屏动画：场记板 SplashActivity（冷启动入口，可跳过） | ✅ |
| 8 | 离线兜底：响应磁盘缓存 + stale-if-error 降级 + 离线提示 | ✅ |
| 9 | 界面扩充：三榜单 Tab、评分徽标、沉浸式详情、下拉刷新、看单角标、转场动画 | ✅ |

## 功能演示

https://github.com/hryhb123/chenzhe/blob/main/docs/demo.mp4

| 首页：看单角标 + 评分徽标 | 下拉刷新（旧列表不清空） | 详情页：沉浸式头图改版 |
| --- | --- | --- |
| ![首页](docs/screenshots/home_watchlist_flag.jpg) | ![下拉刷新](docs/screenshots/pull_refresh.jpg) | ![详情](docs/screenshots/detail_dune.jpg) |

## 界面扩充（步骤 9）

在既有功能之上做的第二轮体验打磨，全部纯客户端改动：

- **首页三榜单 Tab**：正在热门（TMDb popularity 原序）/ 高分榜（本地评分降序）/ 即将上映（上映日 > 今天、日期升序）。切 Tab 纯内存过滤，不再发网络请求；下拉刷新保持当前语境。
- **卡片信息升级**：海报左上评分徽标（★ 7.3），标题下「年份 · 类型1/类型2」行；**已在看单的影片海报右上显示「在看单」蓝色胶囊**——数据来自 `WatchlistRepository.observeWatchedIds()`（Room LiveData），加/移出看单实时翻转，无需手动刷新。
- **详情页沉浸式改版**：头图铺满状态栏（InsetsHelper 适配）、评分圆环 + 人数、上映状态胶囊、类型 chips、基本信息 2×2 卡、剧情简介、「我的操作」区（看单 / 提醒 / 评分 / 分享）。
- **下拉刷新（SwipeRefreshLayout）**：只在列表已有内容时可拉；刷新期间旧数据保持展示、顶部小圈指示，失败不清列表（配合步骤 8 的离线兜底，断网下拉走缓存降级）。
- **Activity 转场动画**：`res/anim` 四件套（open 右滑淡入 / close 回退），统一挂在主题 `windowAnimationStyle`；开屏动画主题保持无转场，避免叠两层动画。
- **踩坑记录**：`render()` 里给 `swipeRefresh.setEnabled()` 传的是**渲染前**的旧值——首次 SUCCESS 帧旧值还是 `false`，之后没有新回调纠正，下拉刷新会永远禁用；要用**重算后**的 `listReady`。定位靠 `uiautomator dump` 读控件 `enabled` 属性，而不是猜。

## TMDb API Key 申请与配置

1. 打开 <https://www.themoviedb.org> 注册账号（邮箱需可收信）。
2. 登录后点右上角头像 → **Settings（设置）**。
3. 左侧选择 **API**，点击 **Request an API Key**。
4. 类型选 **Developer**（个人 / 学习用途），填写：
   - 姓名（Name）、邮箱；
   - Application Name 填 `MovieTracker`；
   - Application URL 可填 GitHub 仓库地址；
   - Application Summary 简单说明「课程设计学习项目，仅本地调试使用」。
5. 提交后一般几分钟内通过，在 **API Key (auth)** 处得到一串 32 位十六进制 Key（v3 认证方式）。
6. 把 Key 写进工程根目录的 `local.properties`：

```properties
tmdb.api.key=你的32位Key
# 可选：国内直连 api.themoviedb.org 不通时，换成可用代理/镜像（必须以 /3/ 结尾）
tmdb.base.url=https://api.themoviedb.org/3/
```

7. 重新构建（`gradlew.bat :app:assembleDebug`）即可自动切换到真实接口。

**安全说明**

- `local.properties` 已在 `.gitignore` 中，Key 不会进入版本库。
- Key 经 Gradle 写入 `BuildConfig.TMDB_API_KEY`，会被编译进 APK，理论上可被反编译取出；课设 / 学习场景可以接受，正式产品应改为由自己的后端代持 Key。
- 未配置 Key 时 App 自动使用内置示例数据（10 部影片），列表 / 详情 / 状态切换全部可用，方便在无网络或无 Key 的电脑上演示。
- 国内网络访问 `api.themoviedb.org`、`image.tmdb.org` 常常超时，这是网络环境问题，不是代码问题；可用代理后通过 `tmdb.base.url` 指向镜像。

## 架构（MVVM 分层）

```
UI 层（Activity + Adapter，只渲染状态）
   │  observe LiveData<UiState<T>>
ViewModel 层（MovieListViewModel / MovieDetailViewModel / WatchlistViewModel）
   │  取消请求、postValue 回主线程
Repository 层（MovieRepository 网络 / WatchlistRepository 本地）
   ├── 电影详情 → Retrofit + OkHttp → TMDb 真实接口（无 Key 时用内置示例数据）
   └── 看单/评分 → Room（LiveData 自动推送，数据库一变 UI 就刷新）
```

- 页面状态统一为 `UiState`：加载中 / 成功 / 空 / 错误，任何分支都有对应视图，不白屏、不崩溃。
- 网络请求由 OkHttp 线程池异步执行，结果通过 `LiveData.postValue` 回到主线程刷新 UI。
- ViewModel 持有请求句柄，`onCleared()` 时取消未完成请求，避免回调泄漏；Activity 重建后复用 ViewModel 中的状态，不会重复请求。

## 数据持久化（Room，步骤 3）

三张表，主键统一用 TMDb 电影 id：

| 表 | 实体 | 作用 |
| --- | --- | --- |
| `movies` | `MovieEntity` | 影视基础信息缓存（标题、海报路径、上映日期、评分、简介） |
| `watchlist` | `WatchlistEntity` | 「想看」看单：一行一部已加入的影视，记录加入时间 |
| `ratings` | `RatingEntity` | 我的评分：1~10 分，重复打分覆盖旧值 |

**线程与生命周期**

- 写操作（加入/移出看单、打分）走 `WatchlistRepository` 的单线程 `ExecutorService`，保证按顺序落库、不占主线程。
- 读操作由 DAO 直接返回 `LiveData<List<...>>`，Room 在主线程推送结果，UI 只负责渲染。
- 页面通过 `ViewModel + LiveData` 观察数据，任何一端增删改都会自动刷新另一端（例如在看单页移出后，详情页按钮同步变回「加入看单」）。

## 图片加载（Glide，步骤 4）

全应用只有 **一个**图片入口：`util/ImageLoader`。列表页、详情页、看单页都调用它，不再各自写 Glide 链式调用。

```java
ImageLoader.load(imageView, url);          // 不需要回调
ImageLoader.load(imageView, url, callback); // 需要同步附属视图时
ImageLoader.clear(imageView);               // ViewHolder 回收时释放
```

| 关注点 | 做法 |
| --- | --- |
| 占位图 | `bg_poster_placeholder`（浅灰底），加载中显示 |
| 错误图 | `bg_poster_error`（浅灰底 + 居中破图图标），加载失败 / 断网未缓存时显示 |
| 地址为空 | 不发起请求，直接显示占位图（示例数据没有海报路径时就是这种情况） |
| 生命周期绑定 | `Glide.with(imageView)` 沿 View 找到宿主 Activity，页面销毁自动取消请求；宿主已销毁时直接跳过加载 |
| 回收复用 | Adapter 的 `onViewRecycled` 调 `ImageLoader.clear()`，快速滚动不堆积请求、不把图错绑到复用的 ViewHolder 上 |
| 磁盘缓存 | `MovieTrackerGlideModule` 里配置：应用私有 `cacheDir/image_cache`，上限 250MB |
| 内存缓存 | 按可用内存重新计算上限（约 20%），命中率高、解码少 |

**断网行为**：Glide 先查内存、再查磁盘缓存，命中就直接显示（不依赖网络）；未命中的才走错误图。
所以只要之前联网看过一遍列表，断网后海报依然完整——未缓存的那些显示错误图，不会崩溃、不会白屏。

**尺寸拼装**：`util/PosterUrls` 统一拼 TMDb 图片地址，按用途选尺寸——列表 `w342`、看单缩略图 `w185`、详情大图 `w780`，
另提供 `PosterUrls.poster(path, "w500")` 这类任意尺寸重载，避免在 UI 层拼接字符串。

**踩坑记录：`@GlideModule` 注解必须显式 import**

`@GlideModule` 注解类在 Glide 主库里就有，源码里必须 `import com.bumptech.glide.annotation.GlideModule`，
漏掉这行会报「找不到符号: 类 GlideModule」。`glide-compiler`（annotationProcessor）负责的是编译期扫描该注解、
生成注册代码，不负责提供注解类本身。本项目只用 `Glide.get(context)` 入口，不生成 `GlideApp`，够用。

```java
import com.bumptech.glide.annotation.GlideModule;
import com.bumptech.glide.module.AppGlideModule;

@GlideModule
public final class MovieTrackerGlideModule extends AppGlideModule { ... }
```

**踩坑记录：不要用 `@Insert(OnConflictStrategy.REPLACE)` 写有外键的父表**

SQLite 的 `REPLACE` 实现是「先 DELETE 再 INSERT」，会触发子表 `ON DELETE CASCADE`，
导致保存评分时把同一条影视的看单记录一起删掉。改用 Room 的 `@Upsert`（内部是 UPDATE + INSERT）解决。

## 看单统计（Room 版本 2→3）

看单页顶部统计卡：`共 N 部 · 已评分 M 部 · 平均分 X.X`，下方按类型分布生成横条
（次数最多的前 3 类，条长按占比缩放）。全部为空时整卡 `GONE`，不留「类型分布：」空前缀。

- `movies` 表新增 `genre_ids` 列（TEXT，逗号分隔），`MIGRATION_2_3` 只做
  `ALTER TABLE ADD COLUMN`，旧行为 NULL、统计时按「未知类型」跳过，**不回填、不删表**，
  升级装机后看单/评分/提醒数据完整保留（已在 Pixel 7 Pro 实测）。
- 计算逻辑抽成纯函数 `domain/stats/MovieStatsCalculator`（输入 影视+评分 对，输出
  total/rated/avg/genreCounts），不依赖 Android，`testDebugUnitTest` 5 个用例覆盖
  空输入、舍入（9.666→9.7）、多值类型计数、同次数按名称字典序、全未评分等边界。
- 类型 id→中文名来自 TMDb 类型清单硬编码映射（`GenreNames`），网络失败也不影响统计展示。

## 上映提醒（WorkManager + Notification，步骤 5）

**数据表 `reminders`**（`ReminderEntity`，Room 版本 1→2）：

| 列 | 含义 |
| --- | --- |
| `movie_id` | 主键，外键 → `movies`，`ON DELETE CASCADE`（删影视即删提醒） |
| `release_date` / `remind_at` | 上映日期快照与计算出的提醒时刻（epoch millis） |
| `enabled` | 开关；关闭只置 0 保留历史 |
| `notified` | **去重标记**：发过通知置 1，重新开启时复位 0 |

`deleteOrphans()` 的 UNION 已加入本表，清理孤儿缓存时提醒一并回收。

**调度规则（`ReminderRules`，纯函数、可单测）**：提醒时刻取**上映前一天 09:00**；
已过前一天但今天上映 → 今天 09:00；已上映/已逾期 → 立即补发；无有效上映日期 →
拒绝设置并提示「该影视没有上映日期，无法设置提醒」。同一规则既用于写库，
也用于 Worker 侧核对，保证「提前 1 天提醒」在代码里只有一处定义。

**后台任务（`ReminderWorker` + `ReminderScheduler`）**：
`enqueueUniquePeriodicWork("release-reminder-check", KEEP, PeriodicWorkRequest 15 分钟)`。
每轮 `fetchDue(now)`（JOIN movies 取标题海报，WHERE `enabled=1 AND notified=0 AND remind_at<=now`），
逐条发通知、**发送成功才置 `notified`**；无待提醒即快速返回。周期任务由系统按约束（网络/省电）择机执行，
不强求秒级准点。

**通知（`ReminderNotifier`）**：Android 8+ 通知渠道 `release_reminders`（IMPORTANCE_HIGH，
在 `MovieTrackerApp.onCreate` 建渠道并保证任务已注册）；样式带影视名、上映日期与提示语，
`largeIcon` 用 Glide `asBitmap` 同步取磁盘缓存海报（3 秒超时，失败降级为无图）；
点击 PendingIntent（FLAG_IMMUTABLE，requestCode=movieId）直接跳对应详情页。

**权限申请与降级（Android 13+）**：详情页点「设置上映提醒」时若
`NotificationManagerCompat.areNotificationsEnabled()` 为 false，先拉起
`POST_NOTIFICATIONS` 运行时授权；**拒绝后 App 一切功能照常**，仅提示条红字显示
「未开启通知权限，提醒无法送达」；Worker 侧无权限时本轮不弹也不置 `notified`，
用户日后在系统设置补授权，下一轮自动补发。开关已开时撤回权限同理（提示 + 暂停送达）。

**入口与状态同步**：详情页按钮「设置上映提醒 / 关闭上映提醒」随 LiveData 翻转，
提示行显示「将于 X月X日 09:00 提醒 / 已到提醒时间，等待后台任务送达 / 上映前一天 09:00 提醒」；
「我的」页副标题展示待提醒数量（`observePendingCount`）。

## 桌面小组件（AppWidget，步骤 6）

首页顶栏 `SearchView` 走 `GET /search/movie`（`MovieListViewModel.searchNow`，收起恢复默认列表），
桌面小组件由三个部分组成：

| 文件 | 职责 |
| --- | --- |
| `widget/MovieWidgetProvider` | 回调入口：`onUpdate/onEnabled` 触发渲染；`onReceive` 拦手动刷新广播；`onDeleted` 清理该实例配置 |
| `widget/WidgetRenderer` | **唯一渲染入口**：后台线程同步查库 → 组 RemoteViews → 逐个实例 `updateAppWidget`；对外只暴露 `refreshNow` / `scheduleRefresh` |
| `widget/WidgetConfigureActivity` | 长按添加时拉起：每实例独立开关「即将上映提醒 / 最近评分」，点「完成」入库存配置并立即重渲染 |
| `widget/WidgetPrefs` | 实例级配置存储（SharedPreferences，key 掺 widgetId）；`onDeleted` 时按 id 清除，防止 widgetId 复用残留 |
| `res/xml/widget_movie_tracker_info` | 元数据：目标 3×3、可横竖缩放、`updatePeriodMillis=1800000`（系统最小 30 分钟）、`configure` 指向配置页 |

**展示内容**（全部来自 Room 本地库，与主 App 同一数据库实例）：

- 看单数量 `countSync()`；
- 最近 3 条即将上映提醒 `fetchUpcoming(3)`，日期胶囊按状态显示「已提醒 / 待发送 / N 天后 / 今天 / 待映」，
  **已提醒项灰底灰字弱化**，未处理项保持琥珀色；
- 最近一次评分 `fetchLatestWithMovie()`；
- 提醒/评分两个区块**可在添加时的配置页按实例开关**，互不影响（看单数量始终显示）；
- 提醒行海报用 Glide `onlyRetrieveFromCache(true)` **只读磁盘缓存**（2 秒超时）——命中即显示，
  断网也能出图；未命中或无海报回退占位背景，绝不发网络请求、不卡渲染线程。

**一键入口**：看单行 → 看单页；提醒/评分行 → 对应详情页；整卡 → 首页；右上角刷新按钮 → 广播重渲染。
所有 PendingIntent 显式 `FLAG_IMMUTABLE`（Android 12+ 要求），requestCode 掺 widgetId 防互相覆盖。

**数据变化主动刷新**：`WatchlistRepository`（加/移出看单、打分、清分）、`ReminderRepository.setReminder`、
`ReminderWorker` 发送成功后都调 `scheduleRefresh`——主线程 Handler **400ms 防抖**合并连续写，
再进渲染线程；系统 30 分钟周期只作兜底。

**空数据**：看单 0 → 数字照常显示、提示变「点我添加 ›」；无提醒 → 「暂无上映提醒，去详情页设一个」；
无评分 → 「还没打过分，去看单试试」（整行仍可点，跳看单页）。任何状态都不会空白或崩溃。

**踩坑记录**

- **RemoteViews 白名单不含 `android.view.View` 和 `Space`**：分隔线用它们会在添加时报
  `Class not allowed to be inflated`、小组件停在加载占位（logcat `W AppWidgetHostView: Error inflating`）。
  最终用 1dp 高、无文字、带背景色的空 `TextView` 充当。
- **冷进程 + 挂起广播（goAsync）**：force-stop 后系统触发 `onUpdate`，进程是缓存态，
  没有挂起广播时会被后台冻结器冻住，渲染线程永远轮不上，小组件停在占位图。
  所有 provider 回调改为 `WidgetRenderer.refreshNow(context, goAsync())`，
  渲染完成后在主线程 `PendingResult.finish()` 解冻。
- **刷新按钮广播**：receiver 是 `exported=false`，必须用**显式 component** 的广播 PendingIntent
  （action 不在 intent-filter 里也没关系）；shell/其他进程发不进去，测试时要走按钮或应用自身 uid。
- **onUpdate 里不能查库**：回调跑在主线程，一律甩给 `WidgetRenderer` 的单线程 Executor。
- **PendingIntent 碰撞**：requestCode 按「类型×100000 + widgetId×10 + 行号」分域，
  否则 `FLAG_UPDATE_CURRENT` 会让不同区域的 PendingIntent 互相覆盖（点了提醒行却跳看单页）。
- 小组件独立于 App 进程：`am force-stop` 主应用后宿主自动重建绑定并重渲染，不崩、不留白；
  飞行模式下冷渲染照常出数据（Room 本地库 + Glide 磁盘缓存海报，全程零网络请求）。

## 开屏动画（步骤 7）

- `SplashActivity` 为 LAUNCHER 冷启动入口：场记板合板动画 → 标题浮现 → 淡出进入首页；动画期间按返回键可直接跳过。
- `MainActivity` 不再是 launcher 入口，但保持 `exported` 方便 adb 直达测试。

## 离线兜底（步骤 8）

- 双层缓存：Glide 图片缓存（步骤 4）之外，本步为 **TMDb 接口响应**增加 OkHttp 磁盘缓存。
- TMDb 响应默认 `Cache-Control: no-store`，应用层拦截器改写为 `public, max-age=300` 后落盘（`cache/tmdb-http`，上限 50 MB，属系统可回收目录）。
- 断网降级（stale-if-error）：请求抛出 IOException 时，以 `only-if-cached, max-stale=30d` 重试一次；命中缓存则给响应打 `X-MT-Offline` 标记；缓存未命中（HTTP 504）则抛出原始网络错误，走正常错误态，不假装离线。
- UI 提示：首页显示「当前离线，展示的是缓存数据」提示条（与"未配置 Key 用示例数据"提示复用同一条，示例模式优先）；详情页以 Toast 提示。断网时看单 / 评分 / 提醒等本地功能不受影响（Room 本地库）。

## 目录结构

```
MovieTracker/
├── app/src/main/
│   ├── java/com/chenzhe/movietracker/
│   │   ├── MainActivity.java                    # 首页：影视列表
│   │   ├── data/
│   │   │   ├── model/                           # Movie / MovieDetail / Genre / MovieListResponse
│   │   │   ├── remote/                          # TMDbApi、TMDbClient、ApiConfig
│   │   │   ├── mock/                            # 示例数据与场景开关
│   │   │   ├── local/                           # Room：entity / dao / AppDatabase / MovieMapper
│   │   │   ├── repository/                      # MovieRepository（网络）、WatchlistRepository、ReminderRepository
│   │   │   ├── reminder/                        # ReminderRules 调度规则、Worker、Scheduler、Notifier
│   │   ├── ui/
│   │   │   ├── common/UiState.java              # 统一页面状态
│   │   │   ├── list/                            # 列表 ViewModel + Adapter
│   │   │   ├── detail/                          # 详情 ViewModel + Activity（含看单 / 评分操作）
│   │   │   └── watchlist/                       # 我的看单 ViewModel + Adapter + Activity
│   │   ├── domain/stats/                        # MovieStatsCalculator 看单统计纯函数（含单测）
│   │   ├── widget/                              # MovieWidgetProvider、WidgetRenderer、WidgetConfigureActivity、WidgetPrefs（桌面小组件）
│   │   └── util/                                # PosterUrls 海报地址、InsetsHelper 系统栏适配
│   ├── res/layout/                              # activity_main、item_movie、activity_movie_detail、activity_watchlist、item_watchlist、widget_movie_tracker
│   ├── res/xml/widget_movie_tracker_info.xml    # 小组件元数据（尺寸/周期/预览）
│   └── AndroidManifest.xml
├── gradle/libs.versions.toml      # 版本目录：所有依赖版本在此锁定
├── build.gradle                   # 顶层构建脚本
├── settings.gradle
└── gradle.properties
```

## 依赖清单（版本见 `gradle/libs.versions.toml`）

- **UI**：AndroidX Core、AppCompat、Material Components、ConstraintLayout、RecyclerView
- **Jetpack**：ViewModel、LiveData（含 livedata-core）、Room（runtime + 注解处理器）、WorkManager
- **网络**：Retrofit、OkHttp（BOM 统一版本）、Gson converter、OkHttp 日志拦截器
- **图片**：Glide（含注解处理器）
- **通知**：通过 AndroidX Core 的 `NotificationCompat` 使用

## 构建与运行

```bash
# 命令行构建（Windows）
gradlew.bat :app:assembleDebug      # 调试包
gradlew.bat :app:assembleRelease    # 交付包（复用 debug 签名，可直接安装）

# 产物
app/build/outputs/apk/debug/app-debug.apk
app/build/outputs/apk/release/app-release.apk
```

或用 Android Studio 打开本目录，直接 Run `app` 配置。

> `local.properties` 中的 `sdk.dir` 是本机 SDK 路径，已被 `.gitignore` 忽略，请勿提交。

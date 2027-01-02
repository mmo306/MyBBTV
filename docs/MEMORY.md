# MyBB TV 项目记忆（交接用）

## 概况
- 工程：`/root/workspace/MyBBTV`（Kotlin + Android View + Media3 ExoPlayer 1.4.1 + OkHttp + Gson + Coil 2.6）
- GitHub：`mmo306/MyBBTV`（公开）；官网 Pages：`https://mmo306.github.io/MyBBTV/`（docs/ 目录）
- 包名 `com.mmo306.mybbtv`，minSdk 21（Android 5.0+），compileSdk 35，targetSdk 35；应用显示名 **MyBB TV**（manifestPlaceholders appLabel，所有 flavor 相同，无 32/64 后缀）
- 三个 flavor：arm32 / arm64 / universal；versionName 2.6.15、versionCode 47（已发布 v2.6.15；2.6.6 未单独发版）
- 许可证：GPL-3.0（LICENSE，仿 PiliPlus）
- 固定签名：GitHub Secrets（SIGN_KEYSTORE_BASE64 / KEYSTORE_PASSWORD / KEY_ALIAS=lumusic / KEY_PASSWORD，LuMusicTV 备份 keystore，CN=Lu Music TV）。本地不可写 .jks/.keystore（安全策略），测试/发布包一律走 CI。
- CI：`.github/workflows/android.yml`；push main → 构建并上传 artifact `MyBBTV-apks`（不发 Release）；push tag `v*` → 发布 Release（名称=版本号不带 v，说明=提交信息+致谢 PiliPlus）。构建产物命名 `MyBBTV_android_<ver>_<sha7>_<abi>.apk`。

## 发版流程
1. 改 `app/build.gradle.kts` versionCode/versionName（当前 2.6.15 / 47），提交详细 commit message（作为 Release 说明）。
2. 推送 main 或直接推 tag `vX.Y.Z`（CI Release workflow 需要 tag push 事件）。
3. 网络特殊：本机 `github.com:443` 经常不可达，`/etc/hosts` 把 github.com→20.205.243.166、api.github.com→20.205.243.168 可通；`git push` 仍可能失败 → 用 GitHub API 推提交（blobs→trees→commits→PATCH refs/heads/main，创建 tag：POST /git/refs refs/tags/vX.Y.Z），触发 CI。
4. `gh run list/watch`，`gh release download` 下载 APK，拷到 `/sdcard/Download/DSH-Go/MyBBTV/`。
5. 用户要求：发布前要等他说「发布」；不要擅自操控他的电视；本地 gradle 会让手机卡顿（少用、分步）。

## 本地构建
`ANDROID_HOME=/opt/android-sdk /opt/gradle/gradle-8.9/bin/gradle :app:assembleUniversalDebug --no-daemon`（termux aapt2 包装 `/opt/termux-bin/aapt2` 已配）。构建卡死可 `:app:clean` 再构建。

## 参考代码
- PiliPlus：`/tmp/PiliPlus`（接口参数、签名、空降助手、历史/收藏等实现参考）
- 云视听文案：`/tmp/yst/res_strings.txt`

## 已实现功能（v2.6.0）
- 首页：透明覆盖式视频列表（半透明圆角卡片、白描边焦点、粉标题、播放标记、封面圆角），分区条全宽 16 分区，推荐来源可选 App/Web/桌面端；账号胶囊内圆形头像（未登录半透明空白圆）。
- 全屏播放：单一共享 PlayerView（TextureView，修复有声无画）、字幕底部、弹幕、空降助手、观看人数、记忆播放进度（回落 durl 也续播）、长按左右匀速快进快退（seek 节流 3 次/秒+松手最终 seek）、加载中显示封面+StrokeTextView 真描边、焦点默认在进度条（thumb 矢量白圆/聚焦粉描边不放大；SeekBar 固定 26dp 高度）。
- 控件：UP 头像（圆形，点开拉 UP 投稿）、关注（+ / 已关，可取消，/x/relation 同步状态）、点赞/踩单色拇指矢量图、投币 B（弹窗 1/2 个，长按直投 1 个；App 接口优先 `/x/v2/view/coin/add` + Web 兜底）、收藏 ☆（长按选收藏夹）、稍后、弹幕、合集横条（自动识别 ugc_season；合集/推荐/投稿循环切换）+ 选集菜单（合集时用合集分集）；长按点赞一键三连（赞/币/藏晃动直到完成）。合集按钮 ▽ 已移除。
- 列表页：历史 / 收藏（全部收藏夹选择）/ 稍后播放；本地缓存 LocalCache（files/cache/c_*.json）+ 增量刷新；三列表自动翻页加载全部；历史显示观看进度、长按删除单条；观看历史上报 heartbeat；列表加载中操作不回滚（feedTouched、lastListPos、UpVideoAdapter 保留焦点滚动）；点击视频走 startFromSource（传来源标识+单条，避免大 Intent 卡死，FeedActivity 轮转列表保持播放）。
- 搜索：屏幕键盘 + 联想 + 综合（含番剧影视）/影视/视频 + 排序；收藏/搜索/关联卡片封面圆角。
- 设置：推荐流来源/条数、音视频（硬解、免登录1080P try_look、CDN ali/hw/cos、画质上限、解码格式 AVC/HEVC/AV1、缓冲时长、缓存大小 100MB、清除视频缓存、启动自动清缓存开关默认关）、播放器（播放顺序、画面尺寸、进度条常显、观看人数）、弹幕全套、外观缩放（ScreenScaler 修正 w/960*scale，改动后 recreate）、其它（HTTP/2 默认开、重试次数/间隔、代理 host:port、空降助手二级设置页、检查更新、关于）。
- 检查更新：GitHub latest release，弹窗右下 不再提醒/取消/更新，应用内下载安装（FileProvider）。
- 网络：IPv4 优先 DNS（Net.ipv4Dns，全部客户端）、HTTP/2 默认开、官方 CDN 优先/避开 mcdn+pcdn、OkHttp 媒体源 + SimpleCache 100MB、封面小图、预约请求错峰（首帧后 700/1600/2200/3600ms）。
- 空降助手：BilibiliSponsorBlock；分类策略（跳过一次/手动/不跳过）、最短时长、统计上报、服务器状态（第三方客户端）。
- 其它：触控支持（点画面显隐控件、进度条拖动、返回手势一致）、所有头像/二维码/图片圆角、自适应圆角图标、fitSystemBars 手机横屏状态栏适配、Touch 全屏等。

## v2.6.1 ~ v2.6.9 更新要点（2027-01-02）
- 焦点保护 FocusRetainer（首页列表/历史收藏列表/搜索网格/相关推荐横条）：记最后聚焦条目，条目被回收或焦点掉到别的条目时拉回；只认 RecyclerView 直接子 View（避免聚焦 rv 自身导致 LayoutParams ClassCastException）；列表头部插入时 offset 同步；reset/hold/refocus 接口。
- DASH 播放失败 ERROR_CODE_IO_UNSPECIFIED 根因：`ManifestDataSource.getUri()` 返回 null → ExoPlayer StatsDataSource.checkNotNull 空指针；改为返回 DataSpec.uri 后 DASH 正常（含 8 小时超长视频），不再回退低清 durl。播放失败自动重试：DASH→durl→备用线路→降清晰度。
- 番剧：首页分区栏默认在 游戏 与 音乐 之间；搜索番剧 tab；PGC 接口 pgcRank/pgcEpisodes/pgcPlay（/pgc/view/web/season + v2 playurl）。
- 首页分区栏：音乐之后分区可增减/排序（Prefs.homeTabs）；首页列表无操作 N 秒自动进全屏（默认 3，0 关）。
- 历史/收藏页：追番 tab；单/双栏按分区记忆（Prefs.libraryDualOf/setLibraryDual）；从列表或双栏按钮按上/返回回当前分区标签。
- 账号：等级原版配色 + 大会员/年度大会员徽章；主页账号胶囊旁与账号页显示硬币（nav 的 money，Prefs.loginCoin）；设置/历史收藏/退出登录图标统一；手机端沉浸全屏（isPhoneDevice→immersiveFullscreen）。
- 全屏播放器：控件 5 秒自动隐藏（焦点在横条/拖进度不隐藏）；点继续播放立即隐藏控件（okDownWhenOverlay 防松手重复 togglePlay）；缓冲提示延迟 450ms 防「加载中↔播放」闪；进度条自定义 drawable `seek_progress.xml`（背景/浅粉缓冲 #FFFFC2D4/粉进度，上下 insets 10dp，聚焦缩放 1.35）；相关推荐/合集/投稿横条：收起只露标题栏（↓ 更多视频），焦点到标题/排序按钮即展开，标题行常显不等加载；排序：排序→最新→最多→倒序（合集也排序）。
- 来自搜索/历史等列表的全屏页：BACK 第一次唤出控件，控件可见时再 BACK 才回来源界面；全屏返回首页列表按实际停留页定位（snapPosition + listRetainer.reset）。
- 搜索：新增「历史搜索」（Prefs.searchHistory 最多 30）；点猜你想搜/历史词条后焦点自动到右侧当前标签；搜索页退格固定 MENU 键；支持 EXTRA_ACTION="clear" 打开即清空聚焦清空按钮。
- 遥控器自定义按键（设置页）：数字键 1~0 绑定 none/history/account/settings/search/search_clear（Prefs.remoteKey）；通过按键打开的界面返回逻辑与正常进入一致。
- 弹幕 DanmakuView：亮白圆润无描边（sans-serif-rounded）；不透明度作用于整个填充色；原版弹幕颜色开关（Prefs.danmakuColor 默认 false）；平滑时间插值（SystemClock 对齐，偏差>400ms 重对齐）；刷新循环常驻（playing setter 重启 ticker）；分段拉取每批 3 段并行+失败重试一次+dmCid 失败重置可再拉。
- 投币：只用 Web `/x/web-interface/coin/add` + csrf（App 接口无 access_key 会「非法访问」）。
- 列表分页：去掉「旧缓存整页命中就提前停」与「不足 pageSize 就停」；收藏夹接口加 platform=web；guard 300 页；LocalCache 默认 cap 5000。
- 主页返回：列表→分区栏→再返回弹「你确定要退出BBTV吗？」（取消/确定右下，默认焦点确定）；菜单键弹窗只剩 刷新列表/搜索视频/编辑首页分区栏/设置。
- TV 调试：`adb connect 192.168.5.104:5555`；screencap 截屏、uiautomator dump 看焦点；电视 logcat 不可读，看 `/sdcard/Android/data/com.mmo306.mybbtv/files/log/mybbtv.log`（App.kt 崩溃兜底写 `[Crash]`）。
- README/官网加「☕ 支持 MyBB TV」（爱发电 https://afdian.com/a/mmo306，assets/screenshots/afdian.png）与「同作者其他作品 lanproxy」；lanproxy 仓库也加了同样板块（作品卡片为 MyBB TV，docs/mybbtv_icon.png）。


## v2.6.10 ~ v2.6.15 更新要点（2027-01-02 晚）
- v2.6.10：修复 Android 5.0/5.1 打开闪退 —— `resources.getColorStateList(id, theme)`、`activity.getColor` 是 API 23 方法，改用 `ContextCompat`。
- v2.6.11：遥控器按键新增操作：弹幕开/关、字幕开/关、关注(追更)、点赞、踩、收藏（runRemoteAction 调 handleAction）；投币修复「非法访问」：改回 App 接口 `/x/v2/view/coin/add`，用 appkey 签名(dfca71928277209b / b5475a8825547a4fc26c7d518eaaa02e) + Cookie（`postSignedApp`，PiliPlus 同款，不需要 access_key），Web 接口 -401 兜底。
- v2.6.12~v2.6.14：弹幕可读性调整：暗色圆角底 → 浅灰色描边（#FFD2D6DA，粗细=字高 7%，圆角连接，随不透明度）。
- v2.6.15：触控修复（Activity.dispatchTouchEvent 手势：双击暂停/播放 onDoubleTap、屏幕横向滑动 seek（全屏 0.8×时长）、长按屏幕临时倍速、点画面空白 hideOverlay、控件 ▶/❚❚ 可点击 togglePlay、SeekBar onSeekStart/End 暂停 ticker 覆盖）；长按倍速（初始双击后长按，后按用户要求改为**单击切换**：绑定「切换倍速」的按键单击开启倍速、再按恢复，Prefs.playBoostSpeed 默认 3f 可选 1.5×~5×）；「遥控器自定义按键」更名「**遥控器相关**」并重构：按功能分类双列显示，点功能 → `captureKey` 按键监听绑定（任一 keyCode，存 Prefs `keymap` 字符串 "keycode=action;..."，自动迁移旧 remote_key_<digit>；同键覆盖、同功能只留一个键）；禁止绑定上下左右/OK/Enter/菜单/返回/音量/静音/电源/Home/待机等系统键；已绑定数字键在功能右下角显示圆圈数字 ⓪~⑨。
- 2.6.15 曾以同版本号重建发布包（功能改动少时：删 release + 删 tag → 推新提交 → 重建同名 tag，让 tag workflow 重新生成同版本 Release 和 APK）。
- 仓库 description / README / 官网功能卡片同步更新了遥控器相关、切换倍速、触控手势等介绍。

## 已知问题 / 待办
- 进度球在电视上仍偶发被纵向拉长（用户暂时搁置）。
- 超长视频（如 3 小时）缓冲久用户说算了不改；DASH 在电视大部分视频会立刻 IO 错误回退 durl（日志：ERROR_CODE_IO_UNSPECIFIED），回退后可播但只有较低清晰度；后续可查 MPD/BaseURL 原因（可能多 BaseURL 或 CDN 拒绝 Range）。
- 数字键快捷刷新分区列表（新内容置顶、旧内容保留下方）——用户说先记着等发话，未实现。
- 相关推荐接口最多 40 条（已不截断为 60 上限）；投稿 App 接口 aid 游标分页（最多 20 页）。
- 分区栏样式：选中=粉红粗体+下划线，聚焦=粉色描边 bg_tab_focus。
- 电视 IP 192.168.5.104:5555（用户不想被操控，除非他明确要求，不要连 adb/电视）。
- 用户偏好：中文简洁；不提问直接做；等他说「发布」才发布；本地少跑 gradle 防手机卡。

## 最近已做（2026-01-01）
- v2.6.0 发布：应用改名 MyBB TV、去掉版本后缀、README 仿 PiliPlus + 声明照搬 + 宣传图（assets/screenshots/promo_main.png、promo_features.png）。
- 改进索引：docs/ 官网（index.html含 SEO/JSON-LD/FAQ/英文、robots.txt、sitemap.xml、MEMORY.md），License GPL-3.0，仓库 topics/description、GitHub Pages。

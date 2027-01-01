# MyBB TV 项目记忆（交接用）

## 概况
- 工程：`/root/workspace/MyBBTV`（Kotlin + Android View + Media3 ExoPlayer 1.4.1 + OkHttp + Gson + Coil 2.6）
- GitHub：`mmo306/MyBBTV`（公开）；官网 Pages：`https://mmo306.github.io/MyBBTV/`（docs/ 目录）
- 包名 `com.mmo306.mybbtv`，minSdk 23，compileSdk 35，targetSdk 35；应用显示名 **MyBB TV**（manifestPlaceholders appLabel，所有 flavor 相同，无 32/64 后缀）
- 三个 flavor：arm32 / arm64 / universal；versionName 2.6.0、versionCode 32（已发布 v2.6.0）
- 许可证：GPL-3.0（LICENSE，仿 PiliPlus）
- 固定签名：GitHub Secrets（SIGN_KEYSTORE_BASE64 / KEYSTORE_PASSWORD / KEY_ALIAS=lumusic / KEY_PASSWORD，LuMusicTV 备份 keystore，CN=Lu Music TV）。本地不可写 .jks/.keystore（安全策略），测试/发布包一律走 CI。
- CI：`.github/workflows/android.yml`；push main → 构建并上传 artifact `MyBBTV-apks`（不发 Release）；push tag `v*` → 发布 Release（名称=版本号不带 v，说明=提交信息+致谢 PiliPlus）。构建产物命名 `MyBBTV_android_<ver>_<sha7>_<abi>.apk`。

## 发版流程
1. 改 `app/build.gradle.kts` versionCode/versionName（当前 2.6.0 / 32），提交详细 commit message（作为 Release 说明）。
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

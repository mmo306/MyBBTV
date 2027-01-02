<div align="center">

## MyBB TV

![GitHub repo size](https://img.shields.io/github/repo-size/mmo306/MyBBTV)
![GitHub Repo stars](https://img.shields.io/github/stars/mmo306/MyBBTV)
![GitHub all releases](https://img.shields.io/github/downloads/mmo306/MyBBTV/total)
![GitHub release (latest by date)](https://img.shields.io/github/v/release/mmo306/MyBBTV)
![License](https://img.shields.io/github/license/mmo306/MyBBTV)

<p>使用 Kotlin + Media3 开发的 BiliBili 第三方 Android TV 客户端</p>
<p>官网 / 介绍页：<a href="https://mmo306.github.io/MyBBTV/">mmo306.github.io/MyBBTV</a></p>

<img src="assets/screenshots/promo_flow.jpg" width="96%" alt="全屏视频流 · 沉浸式大屏体验" />
<img src="assets/screenshots/promo_search.jpg" width="96%" alt="聚合搜索 · 完整互动体验" />
<img src="assets/screenshots/promo_remote.jpg" width="96%" alt="遥控器自定义 · 账号同步" />

</div>

<br/>

## 适配平台

- [x] Android TV
- [x] Android 手机 / Pad

## feat

- [x] 全屏视频流（上下切换，透明覆盖式首页列表）
- [x] 首页分区：推荐 / 热门 / 动画 / 游戏 / 番剧 / 音乐 + 音乐之后分区可自行增减与排序（舞蹈 / 知识 / 科技 / 生活 / 美食 / 动物圈 / 鬼畜 / 时尚 / 娱乐 / 影视 / 资讯）
- [x] 推荐流来源可选：App 端 / Web 端 / 桌面端
- [x] 搜索：屏幕键盘 + 猜你想搜 + 历史搜索 + 综合（含番剧/影视）/ 番剧 / 影视 / 视频 + 排序；点词条后焦点自动跳到右侧结果区
- [x] 播放器：单一共享播放器、字幕、弹幕（区域 / 字号 / 圆润亮白浅灰描边 / 原版弹幕颜色开关 / 不透明度 / 屏蔽词）、进度条缓冲预览条、空降助手、观看人数、记忆播放进度
- [x] 互动：追更（支持取关）、点赞、踩、投币（1/2 个、长按直投）、收藏（默认/自选收藏夹）、稍后再看、长按点赞一键三连
- [x] 合集视频横条自动展示合集分集；相关推荐 / 投稿切换并记忆；横条排序（默认 / 最新 / 最多 / 倒序）、收起时只露标题栏，焦点移到标题即可展开
- [x] 番剧：首页番剧分区、搜索番剧、番剧剧集连播
- [x] 历史播放（追番 / 单栏双栏按分区记忆 / 进度显示 / 单条删除 / 上报观看记录）、收藏夹全列表、稍后播放
- [x] 本地缓存与增量刷新（首页 / 历史 / 收藏 / 稍后）
- [x] **遥控器相关**：自定义按键——按功能分类双列显示，点选功能后进入按键监听、按遥控器键即绑定（可绑打开历史/收藏、账号、设置、搜索、搜索清空，或操作弹幕开关、字幕开关、关注、点赞、踩、收藏、切换倍速），已绑定功能右下角显示带圆圈的对应数字，不支持绑定上下左右/OK/菜单/返回/音量/关机等系统键；**切换倍速**：绑定该功能的按键单击开启倍速、再按恢复（默认 3×，可在设置调 1.5×~5×；长按屏幕可临时倍速）；退格键固定为菜单键
- [x] 账号：等级原版配色、大会员 / 年度大会员徽章、硬币显示（主页账号胶囊旁与账号页）
- [x] 首页无操作自动进入全屏（秒数可调，0 关闭）、退出应用确认弹窗、菜单键弹窗与返回逻辑优化
- [x] 设置：推荐流、音视频（硬解/免登录1080P/CDN/画质/解码格式/缓冲/缓存100MB）、播放器、弹幕、遥控器自定义按键、外观缩放、其它（HTTP/2、重试、代理、空降助手、检查更新）
- [x] 应用内检查更新（GitHub Release 下载安装）、崩溃日志
- [x] 触控手势：单击显隐控件、双击暂停/播放、屏幕横向滑动调进度、长按屏幕倍速、进度条拖动、控件播放按钮可点
- [x] 头像圆角化、自适应图标、Android 5.0+ 适配（手机端沉浸全屏）
- [ ] 等等

<br/>

## 下载

可以从 [Releases](https://github.com/mmo306/MyBBTV/releases) 下载，或克隆仓库拉取代码后在本地编译。

<br/>

## 关键词 / Keywords

MyBB TV、MyBBTV、B站第三方客户端、B站 TV 版、云视听小电视、云视听小电视替代、哔哩哔哩电视版、电视看 B站、B站电视客户端、Android TV、电视盒子、弹幕、字幕、空降助手、SponsorBlock、合集、稍后再看、观看历史、收藏夹、搜索番剧、投币、一键三连、1080P、4K、APK 下载、开源免费。
Bilibili third-party Android TV client, bilibili TV app, danmaku, SponsorBlock, Android TV box, open source.

## 常见问题 FAQ

- **是官方的吗？** 不是，个人开源的 B站第三方客户端，与 B站 / 云视听小电视官方无关。
- **支持 4K / 1080P 吗？** 支持清晰度上限设置（4K / 1080P / 720P / 480P / 360P），实际画质受账号与会员状态限制。
- **电视装哪个包？** arm64-v8a（64 位）、armeabi-v7a（32 位），不确定时装 universal 集合版。
- **支持弹幕字幕吗？** 支持弹幕（区域/字号/彩色/不透明度/屏蔽词）与 CC 字幕。
- **支持历史/收藏/稍后再看吗？** 支持并本地缓存增量刷新；观看历史会同步上报 B站账号。

## 声明

此项目（MyBB TV）是个人为了兴趣而开发，仅用于学习和测试，请于下载后24小时内删除。
所用API皆从官方网站收集，不提供任何破解内容。
在此致敬原作者：[guozhigq/pilipala](https://github.com/guozhigq/pilipala)
在此致敬上游作者：[orz12/PiliPalaX](https://github.com/orz12/PiliPalaX)
本仓库做了更激进的修改，感谢原作者的开源精神。

感谢使用

<br/>

## 致谢

- [bilibili-API-collect](https://github.com/SocialSisterYi/bilibili-API-collect)
- [PiliPlus](https://github.com/bggRGjQaUbCoE/PiliPlus)
- [Media3 / ExoPlayer](https://github.com/androidx/media)
- [OkHttp](https://github.com/square/okhttp)
- [Coil](https://github.com/coil-kt/coil)
- 等等

<br/>
<br/>
<br/>

## ☕ 支持 MyBB TV

MyBB TV 完全免费，没有广告，也没有跟踪，是我用自己的时间修改和维护的。如果你喜欢，请我喝杯咖啡，可以帮助我继续改进它。谢谢！

<a href="https://afdian.com/a/mmo306"><img src="assets/screenshots/afdian.png" width="260" alt="Buy me a coffee" /></a>

<br/>

## 同作者其他作品

<table>
  <tr>
    <td width="150" align="center"><a href="https://github.com/mmo306/lanproxy"><img src="assets/screenshots/lanproxy_icon.png" width="110" alt="lanproxy" /></a></td>
    <td>
      <a href="https://github.com/mmo306/lanproxy"><b>lanproxy</b></a><br/>
      Android 局域网 HTTP 代理切换工具：支持 Root / Shizuku / 无线调试 / 远程 ADB 授权，免 Root 改 WiFi 代理，纯 Java 全架构通用（TV / 盒子 / 手机）。
    </td>
  </tr>
</table>

<br/>

## Star History

<a href="https://star-history.dera.page/#mmo306/MyBBTV&Date">
 <picture>
   <source media="(prefers-color-scheme: dark)" srcset="https://star-history.dera.page/svg?repos=mmo306/MyBBTV&type=Date&theme=dark" />
   <source media="(prefers-color-scheme: light)" srcset="https://star-history.dera.page/svg?repos=mmo306/MyBBTV&type=Date" />
   <img alt="Star History Chart" src="https://star-history.dera.page/svg?repos=mmo306/MyBBTV&type=Date" />
 </picture>
</a>

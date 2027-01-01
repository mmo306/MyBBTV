# MyBBTV

参考「云视听小电视」的抖音式刷视频体验实现的第三方 Android TV 客户端。
数据全部来自 B站 **Web 端接口**（wbi 签名），不是云视听小电视的 TV 端接口。

- 最低支持：**Android 6.0 (API 23)**
- 三个构建变体：`arm32`（仅 32 位）、`arm64`（仅 64 位）、`universal`（32/64 位集合版）

## 操作（遥控器）

打开即进入全屏视频流，没有频道/模块选择页：

| 按键 | 作用 |
| --- | --- |
| 上 / 下 | 切换上一个 / 下一个视频（无限加载推荐流） |
| 确认 / 播放暂停键 | 暂停 / 继续播放 |
| 左 / 右 | 快退 / 快进 10 秒 |
| 菜单键 | 更多：扫码登录、搜索、清晰度上限、弹幕开关、刷新推荐、退出 |
| 返回 | 退出应用 |

界面布局与抖音一致：全屏视频 + 左下角 UP 主/标题/播放量 + 右侧 赞/评/币/藏 数据 +
底部进度条；视频播完自动切下一条。

## 实现要点

- 推荐流：`/x/web-interface/wbi/index/top/feed/rcmd`（wbi 签名，`fresh_idx` 递增分页）
- 视频详情：`/x/web-interface/wbi/view`（未签名的 `view` 会被风控返回 HTML）
- 播放地址：`/x/player/wbi/playurl`（wbi 签名，`fnval=4048` 请求 DASH）
  - 本地把 DASH 流拼成 MPD 交给 ExoPlayer（Media3）
  - DASH 失败自动回退 `fnval=0` 的 MP4 直链
  - 自动预取下一个视频的播放地址
- 弹幕：`/x/v2/dm/web/seg.so` 分段 protobuf 手写解析，自绘滚动弹幕
- 登录：Web 扫码登录（passport.bilibili.com），Cookie 本地持久化
- 搜索：`/x/web-interface/wbi/search/type`，结果以同样的全屏视频流打开

## 构建

推送代码后 GitHub Actions 自动构建三个 APK 并上传 artifact；
打 `v*` tag 会自动发布到 Releases。

```bash
./gradlew assembleRelease
# app/build/outputs/apk/arm32/release/app-arm32-release.apk
# app/build/outputs/apk/arm64/release/app-arm64-release.apk
# app/build/outputs/apk/universal/release/app-universal-release.apk
```

## 说明

- 仅供个人学习与自用；接口、清晰度受 B站 风控与大会员状态影响。
- 未使用 B站 商标与素材，应用名称、图标为自有设计。

# MyBBTV

参考「云视听小电视」的第三方 Android TV 客户端（B站 Web 端接口，wbi 签名）。
界面与交互按云视听小电视的刷视频逻辑独立实现；网络接口的调用方式与签名逻辑参考了
开源项目 [PiliPlus](https://github.com/bggRGjQaUbCoE/PiliPlus)。

- 最低支持：**Android 6.0 (API 23)**
- 三个构建变体：`arm32`（仅 32 位）、`arm64`（仅 64 位）、`universal`（32/64 位集合版）
- 界面按 960dp 设计画布等比缩放：所有字号、间距、控件随屏幕分辨率（720p / 1080p / 4K）同步缩放

## 交互

### 首页（视频列表 + 自动预览）
- 打开即加载推荐视频列表（右侧），左侧自动播放当前聚焦的视频
- 上下键在列表中移动，预览自动切换并起播
- 按 OK 进入全屏播放；右上角「搜索」「登录」可聚焦操作；菜单键打开更多

### 全屏播放
- 控件层（UP 主、标题、播放量/弹幕/时长、赞/评/币/藏、头像、进度条）默认隐藏
- 按任意键短暂显示控件；4.5 秒无操作自动隐藏
- **菜单键**：唤起控件层并把焦点移到「赞」，上下键在 赞 / 评 / 币 / 藏 之间移动，OK 触发操作
- **长按 OK**：一键三连（赞 + 币 + 藏）
- 短按 OK：暂停 / 继续；上 / 下：切换视频；左 / 右：快退 / 快进 10 秒
- 返回键：退出全屏回到首页列表；返回键（全屏内控件层显示时）先收起控件
- 播完自动切到下一条

### 互动（需登录）
- 登录：右上角「登录」→ B站 手机客户端扫码
- 赞 / 取消赞、投币、收藏 / 取消收藏、一键三连，操作结果实时更新到界面
- 搜索：输入关键词，结果以同样的全屏视频流打开

## 实现要点

- 推荐流：`/x/web-interface/wbi/index/top/feed/rcmd`（wbi 签名，`fresh_idx` 递增分页）
- 视频详情：`/x/web-interface/wbi/view`（未签名的 `view` 会被风控返回 HTML）
- 播放地址：`/x/player/wbi/playurl`（`fnval=4048` DASH；本地拼 MPD 给 ExoPlayer，失败回退 MP4 直链）
- 弹幕：`/x/v2/dm/web/seg.so` 分段 protobuf 手写解析，自绘滚动弹幕
- 互动：`/x/web-interface/archive/like`、`/x/web-interface/coin/add`、
  `/x/v3/fav/resource/batch-deal`、`/x/v3/fav/folder/created/list-all`（csrf = bili_jct cookie）
- 登录：`passport.bilibili.com` Web 扫码登录，Cookie 本地持久化

## 构建

推送代码后 GitHub Actions 自动构建三个 APK 并上传 artifact；打 `v*` tag 自动发布到 Releases。

```bash
./gradlew assembleRelease
```

## 说明

- 仅供个人学习与自用；接口、清晰度受 B站 风控与大会员状态影响。
- 未使用 B站 商标与素材，应用名称、图标为自有设计。

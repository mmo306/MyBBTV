# MyBBTV

参考「云视听小电视」的界面布局与遥控器操作逻辑，使用 B站 **Web / App 端接口**
（不是云视听小电视的 TV 端接口）实现的第三方 Android TV 客户端。

- 最低支持：**Android 6.0 (API 23)**
- 三个构建变体：
  - `arm32`：仅 32 位（armeabi-v7a），安装包名 `MyBBTV 32位`
  - `arm64`：仅 64 位（arm64-v8a），安装包名 `MyBBTV 64位`
  - `universal`：32/64 位集合版，安装包名 `MyBBTV`

## 界面

- 顶部频道栏：推荐 / 热门 / 番剧 / 国创 / 电影 / 电视剧 / 纪录片 / 综艺 /
  动画 / 游戏 / 音乐 / 舞蹈 / 知识 / 科技 / 运动 / 汽车 / 生活 / 美食 /
  动物圈 / 鬼畜 / 时尚 / 娱乐 / 影视 / 资讯 / 我的
- 首页大图轮播 + 横向卡片行，卡片聚焦放大、描边高亮
- 详情页：封面、简介、立即播放、选集 / 分P 网格、相关推荐
- 播放页：全屏播放、进度条、清晰度、倍速、弹幕开关、选集、下一集
- 搜索页：搜索视频，结果四列网格
- 我的：扫码登录、观看历史、退出登录

## 播放实现

- 登录：Web 端扫码登录（`passport.bilibili.com`），Cookie 本地保存
- 签名：`wbi` 签名（nav 取 `img_key` / `sub_key` 混排 + MD5）
- 码率：请求 DASH（`fnval=4048`），本地把流拼成 MPD 交给 ExoPlayer（Media3）播放；
  失败自动回退到 durl 的 MP4 直链
- 弹幕：`seg.so` 分段 protobuf 手写解析，自绘滚动弹幕（顶部/底部弹幕暂未绘制）

## 构建

本地：

```bash
./gradlew assembleRelease
# 产物：
# app/build/outputs/apk/arm32/release/app-arm32-release.apk
# app/build/outputs/apk/arm64/release/app-arm64-release.apk
# app/build/outputs/apk/universal/release/app-universal-release.apk
```

推送到 GitHub 后，Actions 会自动构建三个 APK 并上传 artifact；
打 tag（如 `v1.0.0`）时会自动发布到 Releases。

## 说明

- 仅供个人学习与自用；接口与清晰度受 B站 风控与大会员状态影响，随时可能变化。
- 未使用 B站 商标与素材，应用名称、图标为自有设计。

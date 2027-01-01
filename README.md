# MyBBTV

参考「云视听小电视」的第三方 Android TV 客户端（B站 Web 端接口，wbi 签名）。
界面与交互按云视听小电视独立实现；网络接口的调用方式与签名逻辑参考并致谢
开源项目 [PiliPlus](https://github.com/bggRGjQaUbCoE/PiliPlus)。

- 最低支持：**Android 6.0 (API 23)**
- 三个变体：`arm32`（仅 32 位）、`arm64`（仅 64 位）、`universal`（32/64 位集合版）
- 以 960dp 设计画布按屏幕像素宽等比设置 density，720p / 1080p / 4K 同步缩放

## 界面与操作

### 首页（对齐云视听小电视）
- 顶部：`搜索视频`、`历史 / 收藏`、`账号`
- 频道标签：推荐、热门、动画、游戏、音乐、舞蹈、知识、科技、生活、美食、动物圈、鬼畜、时尚、娱乐、影视、资讯
- 左侧视频列表（封面 + 标题，聚焦变粉 + 描边），聚焦即切换右侧预览
- 右侧自动播放预览；右下角「♥ 点赞数」「看原片」
- 按 OK 进入全屏；菜单键：账号 / 历史收藏 / 设置 / 刷新 / 退出

### 全屏播放（对齐云视听小电视）
- 控件层默认隐藏（进入不自动弹出）；按任意键/菜单键显示，5 秒自动收起；暂停时显示并保持，继续播放后自动收起；
  标题、进度条、所有按钮同在控件层，一起显示 / 一起隐藏
- 顶部：标题 + `@UP主 · 播放 · 弹幕`
- 底部自上而下（对齐云视听小电视）：圆形互动按钮 `+ 追更 / 赞 / 踩 / 藏 / 弹幕 / 选集` → 进度条 → 左下胶囊 `自动连播` `CC` `1.0X` `1080P 高清` `设置` + 右下 `当前 / 总时长`
- 最下方横条：`≡ 最新  Ta的作品 (i/n)`，**当前 UP 主的其他视频**（按发布时间倒序，最新在最左；正在播放的视频粉色描边 + 粉色标题高亮）；卡片带标题与「yyyy年M月d日 更新」
- 若 UP 主投稿接口被风控，横条自动回落为「相关推荐」，不会空着
- 菜单键唤起控件并聚焦「赞」，方向键在控件间移动、OK 触发；返回键收起控件
- `设置` 胶囊：云视听风格右侧设置面板
  - 播放方式：自动连播 / 单集循环 / 列表循环 / 播完暂停 / 播完退出
  - 线路：主线路 / 备用线路
  - 更多：清晰度上限 / 倍速 / 画面尺寸 / 弹幕显示区域 / 完整设置
- 缓冲提示：圆角半透明底 + 转圈动画；控件隐藏时底部仍有细进度条（可在设置关闭）
- 长按 OK 一键三连；短按 OK 暂停/继续；上下键切换视频；左右键快退/快进 10 秒；播完自动下一条
- 返回键退出全屏回首页列表

### 账号 / 我的
- 账号卡片：头像、昵称、LV 等级、UID、扫码登录 / 退出登录
- 常用功能：设置、历史 / 收藏、关于我们、登录 / 退出

### 设置（参考 PiliPlus 分类）
- 播放器设置：自动连播、画面尺寸（适应屏幕 / 铺满）、清晰度上限
- 弹幕设置：弹幕开关、**显示区域占比（默认 20%，即屏幕五分之一）**、弹幕字号（小/中/大）、彩色弹幕
- 推荐流设置：每次加载视频数（10 / 15 / 20）
- 其它设置：清除图片缓存、关于与致谢、退出登录

## 接口要点

- 推荐流 `/x/web-interface/wbi/index/top/feed/rcmd`；热门 `popular`；分区 `ranking/v2`、`newlist`；相关 `archive/related`
- 视频详情 `/x/web-interface/wbi/view`（未签名 view 会被风控返回 HTML）
- 播放地址 `/x/player/wbi/playurl`（`fnval=4048` DASH → 本地拼 MPD；失败回退 MP4）
- 弹幕 `/x/v2/dm/web/seg.so` 分段 protobuf 手写解析
- 互动 `/x/web-interface/archive/like`、`coin/add`、`/x/v3/fav/resource/batch-deal`、`/x/relation/modify`（csrf = bili_jct）
- 登录 `passport.bilibili.com` Web 扫码；历史 `history/cursor`；收藏 `fav/folder/created/list-all` + `fav/resource/list`

## 构建

推送后 Actions 自动构建三包；打 `v*` tag 自动发布 Release。本地：`./gradlew assembleRelease`

## 说明

- 仅供个人学习与自用；接口与清晰度受 B站 风控和会员状态影响。
- 未使用 B站 商标与素材。

## 关于发布与签名

- 发布格式对齐 [PiliPlus](https://github.com/bggRGjQaUbCoE/PiliPlus)：Release 名称 = tag（如 `v1.3.2`），
  产物命名 `MyBBTV_android_<版本>_<commit7>_<abi>.apk`（abi = `armeabi-v7a` / `arm64-v8a` / `universal`），
  发布说明包含「特别鸣谢 PiliPlus」与本次更新内容。特别感谢 PiliPlus 项目。
- 固定签名：仓库配置以下 4 个 Actions Secret 后，流水线会用同一把发布密钥签名，升级不用卸载重装：
  - `SIGN_KEYSTORE_BASE64`：keystore 文件（jks）的 base64
  - `KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`
  未配置时自动退回 debug 签名（仅测试用）。

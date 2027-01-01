package com.mmo306.mybbtv.model

/** 空降助手分类定义（名称 / 说明，对齐 BilibiliSponsorBlock） */
enum class SponsorMeta(val key: String, val label: String, val desc: String) {
    SPONSOR("sponsor", "赞助广告", "付费推广、推荐和直接广告。不是自我推广或免费提及他们喜欢的商品/创作者/网站/产品。"),
    SELFPROMO("selfpromo", "无偿/自我推广", "类似于“赞助广告”，但无报酬或是自我推广。包括有关商品、捐赠的部分或合作者的信息。"),
    EXCLUSIVE("exclusive_access", "独家访问/抢先体验", "仅用于对整个视频进行标记。适用于展示UP主免费或获得补贴后使用的产品、服务或场地的视频。"),
    INTERACTION("interaction", "三连/互动提醒", "视频中间简短提醒观众来一键三连或关注。如果片段较长，或是有具体内容，则应分类为自我推广。"),
    POI("poi_highlight", "精彩时刻/重点", "大部分人都在寻找的空降时间。类似于“封面在12:34”的评论。"),
    INTRO("intro", "过场/开场动画", "没有实际内容的间隙片段。可以是暂停、静态帧或重复动画。不适用于包含内容的过场。"),
    OUTRO("outro", "鸣谢/结束画面", "致谢画面或片尾画面。不包含内容的结尾。"),
    PREVIEW("preview", "回顾/摘要", "展示此视频或同系列视频将出现的画面集锦，片段中所有内容都将在之后的正片中再次出现。"),
    FILLER("filler", "填充内容/前黑/后黑", "搬运视频片头片尾的纯粹填充内容，如黑屏或无关画面，与视频主体内容无实际意义和关联。"),
    OFFTOPIC("music_offtopic", "音乐/非音乐部分", "仅用于音乐视频。此分类只能用于音乐视频中未包括于其他分类的部分。"),
    EXPOSITION("exposition", "离题闲聊/玩笑", "仅作为填充内容或增添趣味而添加的离题片段，这些内容对理解视频的主要内容和意义并非必需。"),
    JUMPSCARE("jump_scare", "惊吓片段", "突发大音量、跳脸、恐怖音效及意外惊吓。")
}

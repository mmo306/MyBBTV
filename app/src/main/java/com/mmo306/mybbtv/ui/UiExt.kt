package com.mmo306.mybbtv.ui

import android.content.Context

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

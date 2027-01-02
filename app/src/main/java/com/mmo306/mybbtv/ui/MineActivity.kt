package com.mmo306.mybbtv.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.transform.CircleCropTransformation
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.coverUrl
import com.mmo306.mybbtv.net.Api
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** 账号 / 我的 页面（云视听小电视的账号页精简版） */
class MineActivity : Activity() {

    private data class Func(val icon: Int, val label: String, val action: () -> Unit)

    private lateinit var avatar: ImageView
    private lateinit var tvName: TextView
    private lateinit var tvInfo: TextView
    private lateinit var tvLevel: TextView
    private lateinit var tvVip: TextView
    private lateinit var tvCoin: TextView
    private lateinit var btnAccount: TextView
    private lateinit var rvFuncs: RecyclerView
    private lateinit var funcAdapter: FuncAdapter
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var funcs = ArrayList<Func>()

    private var attachedScale = 100

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(ScreenScaler.wrap(newBase))
        attachedScale = com.mmo306.mybbtv.Prefs.appScale
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_mine)
        fitSystemBars()
        avatar = findViewById(R.id.avatar)
        tvName = findViewById(R.id.tvName)
        tvInfo = findViewById(R.id.tvInfo)
        tvLevel = findViewById(R.id.tvLevel)
        tvVip = findViewById(R.id.tvVip)
        tvCoin = findViewById(R.id.tvCoin)
        btnAccount = findViewById(R.id.btnAccount)
        rvFuncs = findViewById(R.id.rvFuncs)

        funcAdapter = FuncAdapter { f -> f.action() }
        rvFuncs.layoutManager = GridLayoutManager(this, 4)
        rvFuncs.adapter = funcAdapter
        rvFuncs.overScrollMode = View.OVER_SCROLL_NEVER

        btnAccount.setOnClickListener {
            if (Api.isLogin()) {
                AlertDialog.Builder(this, R.style.AppDialog)
                    .setTitle("退出登录")
                    .setMessage("确定退出当前登录账号？")
                    .setPositiveButton("退出") { _, _ -> Api.logout(); render() }
                    .setNegativeButton("取消", null)
                    .show()
            } else {
                startActivity(Intent(this, LoginActivity::class.java))
            }
        }
        render()
    }

    private fun render() {
        val logged = Api.isLogin()
        if (logged) {
            tvName.text = Api.loginName().ifBlank { "已登录" }
            val lvInt = Api.loginLevelInt().coerceIn(0, 6)
            tvLevel.text = "LV" + lvInt
            tvLevel.setTextColor(levelColor(lvInt))
            val vipText = if (Api.loginVipStatus() == 1) {
                val lbl = Api.loginVipLabel()
                when {
                    lbl.isNotBlank() -> lbl
                    Api.loginVipType() == 2 -> "年度大会员"
                    Api.loginVipType() == 1 -> "大会员"
                    else -> ""
                }
            } else ""
            tvVip.text = if (vipText.isNotEmpty()) vipText else "大会员"
            tvVip.setTextColor(if (vipText.isNotEmpty()) android.graphics.Color.parseColor("#FFF25D8C") else android.graphics.Color.parseColor("#FF6B6560"))
            val info = StringBuilder()
            val lv = Api.loginLevel()
            if (Api.loginMid() > 0) info.append("UID ").append(Api.loginMid())
            tvInfo.text = info.toString().ifBlank { "已登录 B站 账号" }
            if (Api.loginFace().isNotBlank()) {
                avatar.load(coverUrl(Api.loginFace(), "@200w_200h_1c")) {
                    crossfade(false)
                    transformations(coil.transform.RoundedCornersTransformation(38f * resources.displayMetrics.density))
                }
            }
            tvCoin.visibility = View.VISIBLE
            tvCoin.text = "硬币 " + Api.loginCoins()
            btnAccount.text = "退出登录"
        } else {
            tvName.text = "未登录"
            tvLevel.text = ""
            tvVip.text = "大会员"
            tvVip.setTextColor(android.graphics.Color.parseColor("#FF6B6560"))
            tvCoin.visibility = View.GONE
            tvInfo.text = "扫码登录后可同步历史、收藏与互动"
            avatar.setImageDrawable(null)
            btnAccount.text = "扫码登录"
        }
        funcs = arrayListOf(
            Func(R.drawable.ic_settings, "设置") { startActivity(Intent(this, SettingsActivity::class.java)) },
            Func(R.drawable.ic_history, "历史 / 收藏") { startActivity(Intent(this, LibraryActivity::class.java)) },
            Func(R.drawable.ic_info, "关于我们") { showAbout() },
            if (logged) Func(R.drawable.ic_logout, "退出登录") {
                AlertDialog.Builder(this, R.style.AppDialog)
                    .setTitle("退出登录")
                    .setMessage("确定退出当前登录账号？")
                    .setPositiveButton("退出") { _, _ -> Api.logout(); render() }
                    .setNegativeButton("取消", null)
                    .show()
            } else Func(R.drawable.ic_logout, "扫码登录") {
                startActivity(Intent(this, LoginActivity::class.java))
            }
        )
        funcAdapter.setAll(funcs)
    }

    private fun levelColor(level: Int): Int = when (level) {
        1 -> android.graphics.Color.parseColor("#FFBFBFBF")
        2 -> android.graphics.Color.parseColor("#FF95DDDD")
        3 -> android.graphics.Color.parseColor("#FF7BA7FF")
        4 -> android.graphics.Color.parseColor("#FFA78BFF")
        5 -> android.graphics.Color.parseColor("#FFFF8A5B")
        6 -> android.graphics.Color.parseColor("#FFFF4E4E")
        else -> android.graphics.Color.parseColor("#FF8E8E8E")
    }

    private fun showAbout() {
        AlertDialog.Builder(this, R.style.AppDialog)
            .setTitle("关于 MyBBTV")
            .setMessage(
                "版本：2.0.0\n\n" +
                    "界面与交互参考云视听小电视；数据来自 B站 Web 端接口。\n\n" +
                    "接口调用方式与签名逻辑参考并致谢开源项目 PiliPlus：\n" +
                    "https://github.com/bggRGjQaUbCoE/PiliPlus\n\n" +
                    "本应用为个人自用第三方客户端，与 B站、云视听小电视官方无关。"
            )
            .setPositiveButton("知道了", null)
            .show()
    }

    override fun onResume() {
        super.onResume()
        render()
        if (Api.isLogin()) {
            scope.launch {
                try {
                    Api.refreshNav()
                    render()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private class FuncAdapter(private val onClick: (Func) -> Unit) : RecyclerView.Adapter<FuncAdapter.VH>() {
        private var items: List<Func> = emptyList()

        fun setAll(list: List<Func>) {
            items = ArrayList(list)
            notifyDataSetChanged()
        }

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val icon: ImageView = v.findViewById(R.id.icon)
            val label: TextView = v.findViewById(R.id.label)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_mine_func, parent, false)
            val vh = VH(v)
            v.setOnFocusChangeListener { view, focused ->
                val s = if (focused) 1.04f else 1f
                view.animate().scaleX(s).scaleY(s).setDuration(110).start()
            }
            v.setOnClickListener { onClick(items[vh.bindingAdapterPosition]) }
            return vh
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val f = items[position]
            holder.icon.setImageResource(f.icon)
            holder.label.text = f.label
        }

        override fun getItemCount(): Int = items.size
    }
}

package com.doubao.worldtour.audio

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.SoundPool
import com.doubao.worldtour.R

/** 一类可单独开关的音效。 */
data class SfxCategory(val key: String, val label: String, val desc: String, val sample: String)

/** 轻量原生音效播放器（SoundPool），全部音效为本地合成资源，离线可用。 */
class Sfx(context: Context) {
    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(12)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val sounds = HashMap<String, Int>()
    private val loaded = HashSet<Int>()
    private val pending = HashMap<Int, String>()
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = appContext.getSharedPreferences("wtm_sfx", Context.MODE_PRIVATE)

    // 音效 → 分类
    private val categoryOfSound: Map<String, String> = mapOf(
        "click" to "ui",
        "hop" to "hop",
        "turn" to "turn",
        "dice" to "dice", "dice_roll" to "dice", "dice_land" to "dice",
        "coin" to "coin", "sell" to "coin",
        "buy" to "build", "build" to "build",
        "card" to "card", "jail" to "card",
        "win" to "result", "fail" to "result"
    )

    /** 可在「音效设置」中单独开关的分类（顺序即界面顺序）。 */
    val categories: List<SfxCategory> = listOf(
        SfxCategory("dice", "骰子滚动与落定", "掷骰时骰子连续翻滚的咔嗒声 + 两颗先后落定的清脆声", "dice_roll"),
        SfxCategory("hop", "棋子跳动", "棋子逐格起跳时的弹跳声", "hop"),
        SfxCategory("coin", "金币与交易", "收过路费、付款、税罚、拆楼卖地到账", "coin"),
        SfxCategory("build", "买地与建房", "买下城市、加盖楼层、建成地标酒店", "buy"),
        SfxCategory("card", "卡牌与事件", "抽牌、洗牌、翻牌、进出监狱", "card"),
        SfxCategory("turn", "轮到我提示", "轮到本机玩家行动时的提示音", "turn"),
        SfxCategory("ui", "按钮点击", "按钮、切格、面板的点击反馈", "click"),
        SfxCategory("result", "胜负结算", "胜利 / 失败结算音乐", "win")
    )

    private val catCache = HashMap<String, Boolean>()

    @Volatile
    private var masterOn: Boolean = prefs.getBoolean("master", true)

    /** 总开关；读写同一 SharedPreferences，重启后保持。 */
    var enabled: Boolean
        get() = masterOn
        set(v) {
            masterOn = v
            prefs.edit().putBoolean("master", v).apply()
        }

    init {
        categories.forEach { c -> catCache[c.key] = prefs.getBoolean("cat_${c.key}", true) }
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) loaded.add(sampleId)
        }
        load("click", R.raw.click)
        load("hop", R.raw.hop)
        load("turn", R.raw.turn)
        load("dice", R.raw.dice)
        load("dice_roll", R.raw.dice_roll)
        load("dice_land", R.raw.dice_land)
        load("coin", R.raw.coin)
        load("buy", R.raw.buy)
        load("build", R.raw.build)
        load("card", R.raw.card)
        load("jail", R.raw.jail)
        load("win", R.raw.win)
        load("fail", R.raw.fail)
        load("sell", R.raw.sell)
    }

    private fun load(name: String, resId: Int) {
        val id = pool.load(appContext, resId, 1)
        sounds[name] = id
        pending[id] = name
    }

    fun isOn(key: String): Boolean = catCache[key] ?: true

    fun setOn(key: String, on: Boolean) {
        catCache[key] = on
        prefs.edit().putBoolean("cat_$key", on).apply()
    }

    fun setAll(on: Boolean) {
        categories.forEach { c ->
            catCache[c.key] = on
            prefs.edit().putBoolean("cat_${c.key}", on)
        }
        prefs.edit().apply()
    }

    fun play(name: String, volume: Float = 1f, rate: Float = 1f) {
        if (!masterOn) return
        val cat = categoryOfSound[name] ?: return
        if (!isOn(cat)) return
        val id = sounds[name] ?: return
        try {
            pool.play(id, volume.coerceIn(0f, 1f), volume.coerceIn(0f, 1f), 1, 0, rate.coerceIn(0.5f, 2f))
        } catch (_: Exception) {
        }
    }

    /** 试听某个分类的代表音效（忽略分类开关，只受总开关控制）。 */
    fun preview(key: String) {
        if (!masterOn) return
        val sample = categories.firstOrNull { it.key == key }?.sample ?: return
        val id = sounds[sample] ?: return
        try {
            pool.play(id, 0.75f, 0.75f, 1, 0, 1f)
        } catch (_: Exception) {
        }
    }

    fun release() {
        try { pool.release() } catch (_: Exception) {}
    }
}

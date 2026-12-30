package com.doubao.worldtour.game

import java.security.SecureRandom
import kotlin.random.Random

/**
 * 直接由系统加密熵源（SecureRandom）驱动的随机数：每次取值都来自系统真随机，
 * 不使用可复现的固定种子，避免两局骰子序列雷同。
 */
class SecureKotlinRandom : Random() {
    private val sr = SecureRandom()
    override fun nextBits(bitCount: Int): Int {
        if (bitCount <= 0) return 0
        return sr.nextInt() ushr (32 - bitCount.coerceAtMost(32))
    }
}

fun secureRandom(): Random = SecureKotlinRandom()

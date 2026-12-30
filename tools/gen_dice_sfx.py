#!/usr/bin/env python3
"""合成更真实的骰子音效：
- dice_roll.wav：骰子落桌后连续翻滚、逐渐减速的“咔嗒”声（约 0.95 秒，与掷骰动画时长对齐）
- dice_land.wav：两颗骰子先后落定的两声清脆“嗒”，带一点桌面共鸣
仅用 numpy 生成 44.1kHz / 16bit 单声道 WAV，无外部素材。
"""
import numpy as np, wave, struct, sys, os

SR = 44100
rng = np.random.default_rng(20261222)

def bandnoise(n, lo, hi):
    x = rng.standard_normal(n)
    X = np.fft.rfft(x)
    f = np.fft.rfftfreq(n, 1.0 / SR)
    mask = np.exp(-((np.log(np.maximum(f, 1.0)) - np.log((lo * hi) ** 0.5)) ** 2) / (2 * (0.55 * np.log(hi / lo)) ** 2))
    y = np.fft.irfft(X * mask, n)
    return y / (np.max(np.abs(y)) + 1e-9)

def click(dur=0.085, pitch=1.0, bright=1.0, body=1.0):
    """单次硬质塑料骰子撞击声。"""
    n = int(SR * dur)
    t = np.arange(n) / SR
    # 宽频瞬态
    nz = bandnoise(n, 1400 * bright, 6500)
    env_n = np.exp(-t / 0.0045)
    # 塑料共鸣：两三个非谐波阻尼正弦
    reson = (
        0.9 * np.sin(2 * np.pi * 2350 * pitch * t) * np.exp(-t / 0.012) +
        0.55 * np.sin(2 * np.pi * 3520 * pitch * t + 0.6) * np.exp(-t / 0.008) +
        0.35 * np.sin(2 * np.pi * 1580 * pitch * t + 1.1) * np.exp(-t / 0.016)
    )
    # 桌面木质低频“咚”
    low = body * np.sin(2 * np.pi * 190 * t) * np.exp(-t / 0.028)
    y = 0.85 * nz * env_n + 0.42 * reson + 0.30 * low
    # 2ms 淡入避免咔哒爆音
    a = int(SR * 0.0015)
    y[:a] *= np.linspace(0, 1, a)
    return y

def place(buf, sig, at, gain=1.0):
    i = int(at * SR)
    end = min(len(buf), i + len(sig))
    if end > i:
        buf[i:end] += sig[: end - i] * gain

def write_wav(path, y, peak=0.86):
    y = np.asarray(y, dtype=np.float64)
    m = np.max(np.abs(y)) + 1e-9
    y = y / m * peak
    # 结尾 8ms 淡出
    f = min(len(y), int(SR * 0.012))
    y[-f:] *= np.linspace(1, 0, f)
    data = (np.clip(y, -1, 1) * 32767).astype(np.int16)
    with wave.open(path, "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes(b"".join(struct.pack("<h", int(v)) for v in data))

def make_roll():
    dur = 0.98
    n = int(SR * dur)
    buf = np.zeros(n)
    # 翻滚摩擦底噪：先强后弱、带轻微起伏
    bed = bandnoise(n, 500, 2600) * 0.10
    t = np.arange(n) / SR
    env = np.exp(-t / 0.36) * (0.55 + 0.45 * np.abs(np.sin(2 * np.pi * 7.5 * t + 0.3)))
    env[: int(SR * 0.02)] *= np.linspace(0, 1, int(SR * 0.02))
    buf += bed * env
    # 撞击序列：间隔逐渐拉长（越来越慢），振幅逐渐减小但偶有重敲
    times = [0.012, 0.048, 0.090, 0.138, 0.192, 0.256, 0.330, 0.418, 0.522, 0.640, 0.775, 0.900]
    for k, tt in enumerate(times):
        prog = k / (len(times) - 1)
        pitch = 1.0 + rng.uniform(-0.10, 0.12)
        gain = (1.0 - 0.55 * prog) * rng.uniform(0.72, 1.0)
        place(buf, click(pitch=pitch, bright=1.0 - 0.25 * prog, body=1.0 - 0.4 * prog), tt, gain)
    return buf

def make_land():
    dur = 0.46
    n = int(SR * dur)
    buf = np.zeros(n)
    place(buf, click(dur=0.10, pitch=1.0, bright=1.05, body=1.25), 0.012, 1.0)
    place(buf, click(dur=0.12, pitch=0.92, bright=0.92, body=1.35), 0.088, 0.86)
    # 轻微余震弹跳
    place(buf, click(dur=0.07, pitch=1.06, bright=0.85, body=0.5), 0.19, 0.34)
    place(buf, click(dur=0.06, pitch=1.10, bright=0.80, body=0.4), 0.248, 0.18)
    return buf

if __name__ == "__main__":
    out = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res", "raw")
    os.makedirs(out, exist_ok=True)
    write_wav(os.path.join(out, "dice_roll.wav"), make_roll())
    write_wav(os.path.join(out, "dice_land.wav"), make_land())
    print("generated dice_roll.wav / dice_land.wav")

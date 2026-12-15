// Top-level build file.
plugins {
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.1.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.20" apply false
    // ColorOS Watch：把 OPPO 表冠鼠标滚动转成 Wear Compose 原生 rotary 输入，并补齐缺失的 Wear 触觉常量
    id("cc.star0.wear.lib.cnwearoverlay") version "1.3.0" apply false
}

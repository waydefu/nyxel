package io.github.waydefu.nyxel

import android.app.Application

class NyxelApp : Application() {
    val graph by lazy { AppGraph(this) }
}

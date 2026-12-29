package com.snain.ergolhardwareinput

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Only lets Android find the keyboard layout declared in the manifest. */
class LayoutReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Unit
}

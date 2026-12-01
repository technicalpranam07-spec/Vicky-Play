package com.vickyplay.app.helpers

import android.content.Context
import androidx.core.content.ContextCompat

object DisplayHelper {
    fun supportsHdr(context: Context) = ContextCompat.getDisplayOrDefault(context).isHdr
}

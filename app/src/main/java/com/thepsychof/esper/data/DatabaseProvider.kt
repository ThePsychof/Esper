package com.thepsychof.esper.data

import android.content.Context

object DatabaseProvider {
    @Volatile
    private var database: EsperDatabase? = null

    fun get(context: Context): EsperDatabase =
        database ?: synchronized(this) {
            database ?: EsperDatabase.getInstance(context.applicationContext).also { database = it }
        }
}

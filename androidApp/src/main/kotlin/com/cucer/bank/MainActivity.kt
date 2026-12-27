package com.cucer.bank

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        val vault = PreferencesVault(getSharedPreferences("bank", Context.MODE_PRIVATE))
        setContent { App(vault) }
    }
}

/** Keeps the texts in the app's private preferences. The manifest keeps them out of cloud backups. */
private class PreferencesVault(private val preferences: SharedPreferences) : Vault {
    override fun read(name: String): String? = preferences.getString(name, null)
    override fun write(name: String, text: String) = preferences.edit().putString(name, text).apply()
}

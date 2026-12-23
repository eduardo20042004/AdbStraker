package com.revivelink.host

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

class HeadlessTriggerActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            HostService.start(this)
            Toast.makeText(this, "AdbStraker Helper ativo e pronto", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Erro ao iniciar o Helper: ${e.message}", Toast.LENGTH_LONG).show()
        }
        finish()
    }
}

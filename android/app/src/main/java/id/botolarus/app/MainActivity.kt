package id.botolarus.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import id.botolarus.app.ui.BotolArusRoot
import id.botolarus.app.ui.theme.BotolTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = androidx.activity.SystemBarStyle.light(0, 0))
        val engine = (application as BotolArusApp).engine
        setContent {
            BotolTheme {
                BotolArusRoot(engine)
            }
        }
    }
}

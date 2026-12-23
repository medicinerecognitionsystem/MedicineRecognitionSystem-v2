package np.edu.mrs.swetsandhya

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import np.edu.mrs.swetsandhya.ui.ScannerScreen
import np.edu.mrs.swetsandhya.ui.SwetSandhyaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Always light, so the bars need dark icons whatever the system theme.
        val light = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = light, navigationBarStyle = light)
        setContent {
            SwetSandhyaTheme { ScannerScreen() }
        }
    }
}

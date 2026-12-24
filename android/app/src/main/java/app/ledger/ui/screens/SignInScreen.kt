package app.ledger.ui.screens

import android.app.Activity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ledger.LedgerApp
import app.ledger.R
import app.ledger.ui.components.Field
import app.ledger.ui.components.LocalMessenger
import app.ledger.ui.components.Num
import app.ledger.ui.components.PrimaryButton
import app.ledger.ui.components.SecondaryButton
import app.ledger.ui.theme.LedgerColors
import kotlinx.coroutines.launch

@Composable
fun SignInScreen() {
    val auth = LedgerApp.instance.auth
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var devUser by remember { mutableStateOf("dev-user") }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(10.dp))
            Text("Ledger", style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.height(24.dp))
        Text(
            "Every rupee you earn and spend, in one ruled ledger",
            style = MaterialTheme.typography.displaySmall,
        )
        Text(
            "Import bank statements, see where the month went, and keep budgets, goals and GST records in the same place.",
            style = MaterialTheme.typography.bodyLarge, color = LedgerColors.TextSecondary,
        )
        PreviewCard()
        Spacer(Modifier.height(8.dp))
        if (auth.devMode) {
            Text("Developer sign-in", style = MaterialTheme.typography.titleSmall)
            Text("This debug build talks to ${app.ledger.BuildConfig.API_BASE} with dev auth.",
                style = MaterialTheme.typography.bodySmall)
            Field("User ID", devUser, { devUser = it.trim() }, capitalization = KeyboardCapitalization.None)
            PrimaryButton("Sign in", onClick = { auth.devSignIn(devUser.ifBlank { "dev-user" }) }, modifier = Modifier.fillMaxWidth())
        } else {
            PrimaryButton(
                "Continue with Google",
                busy = busy,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    scope.launch {
                        busy = true
                        messenger.attempt { auth.signIn(context as Activity) }
                        busy = false
                    }
                },
            )
            Text("Use your Google account. Ledger never sees your password.",
                style = MaterialTheme.typography.bodySmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Lock, null, tint = LedgerColors.TextMuted, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text("Encrypted connection. Your session stays on this phone.", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun PreviewCard() {
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(LedgerColors.Surface).border(1.dp, LedgerColors.Border, shape).padding(16.dp),
    ) {
        Text("Closing balance", style = MaterialTheme.typography.labelMedium, color = LedgerColors.TextMuted)
        Num("₹84,240", size = 26.sp, weight = FontWeight.Medium)
        Text("1–17 Nov 2026", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(12.dp))
        listOf(Triple("Prestige Lakeside", "Housing", "−₹22,000"), Triple("BigBasket", "Groceries", "−₹1,840"),
            Triple("Airtel Fiber", "Utilities", "−₹999")).forEach { (name, category, amount) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.bodyMedium)
                    Text(category, style = MaterialTheme.typography.bodySmall)
                }
                Num(amount)
            }
        }
    }
}

package app.liseron.ui.lock

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Pattern
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import app.liseron.security.DeviceAuth
import app.liseron.security.LockManager
import app.liseron.security.LockType
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot

/** Prevents screenshots and hides the content in the recent apps screen. */
@Composable
fun SecureWindow() {
    val window = LocalActivity.current?.window
    DisposableEffect(window) {
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

/** Shows [content] only once the hidden-library lock is open. */
@Composable
fun LockGate(lock: LockManager, secure: Boolean = true, onCancel: () -> Unit, content: @Composable () -> Unit) {
    val unlocked by lock.unlocked.collectAsState()
    val type by lock.type.collectAsState()
    if (secure) SecureWindow()
    if (type == LockType.NONE || unlocked) content()
    else UnlockScreen(lock, onCancel)
}

@Composable
fun UnlockScreen(lock: LockManager, onCancel: () -> Unit) {
    val type by lock.type.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var lockout by remember { mutableLongStateOf(lock.lockoutRemaining()) }
    var patternError by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val haptics = LocalHapticFeedback.current

    LaunchedEffect(attempt) {
        lockout = lock.lockoutRemaining()
        while (lockout > 0) { delay(500); lockout = lock.lockoutRemaining() }
    }
    BackHandler(onBack = onCancel)

    fun check(secret: String): Boolean {
        val ok = lock.verify(secret)
        if (!ok) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            error = if (type == LockType.PATTERN) "Schéma incorrect" else "Mot de passe incorrect"
            attempt++
        }
        return ok
    }

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth()) { TextButton(onClick = onCancel) { Text("Annuler") } }
            Spacer(Modifier.height(24.dp))
            Icon(Icons.Filled.Lock, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Text(
                when {
                    lockout > 0 -> "Trop d'essais. Réessayez dans ${(lockout + 999) / 1000} s"
                    error != null -> error!!
                    type == LockType.PATTERN -> "Dessinez votre schéma"
                    type == LockType.DEVICE -> "Utilisez le verrouillage du téléphone"
                    else -> "Saisissez votre mot de passe"
                },
                color = if (error != null || lockout > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
            )
            if (type == LockType.PATTERN) {
                PatternPad(
                    enabled = lockout == 0L,
                    error = patternError,
                    onComplete = { p ->
                        val ok = check(encodePattern(p))
                        patternError = !ok
                        ok
                    },
                    onStart = { patternError = false },
                    modifier = Modifier.widthIn(max = 340.dp).fillMaxWidth(),
                )
            } else if (type == LockType.DEVICE) {
                val activity = LocalActivity.current as? FragmentActivity
                val available = DeviceAuth.isAvailable(androidx.compose.ui.platform.LocalContext.current)
                val launch = { activity?.let { DeviceAuth.authenticate(it, onSuccess = { lock.onDeviceAuthenticated() }) } }
                if (!available) {
                    Text(
                        "Le téléphone n'a plus de verrouillage d'écran. Réactivez-le (code, schéma ou empreinte) dans les réglages d'Android.",
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    LaunchedEffect(Unit) { launch() }
                    Button(onClick = { launch() }) {
                        Icon(Icons.Filled.Fingerprint, null)
                        Text("  Déverrouiller")
                    }
                }
            } else {
                PasswordField(enabled = lockout == 0L, label = "Mot de passe", onSubmit = { check(it) })
            }
        }
    }
}

@Composable
private fun PasswordField(enabled: Boolean, label: String, onSubmit: (String) -> Boolean) {
    var value by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        OutlinedTextField(
            value = value, onValueChange = { value = it },
            label = { Text(label) },
            singleLine = true, enabled = enabled,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (!onSubmit(value)) value = "" }),
            trailingIcon = {
                IconButton(onClick = { visible = !visible }) {
                    Icon(if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "Afficher")
                }
            },
            modifier = Modifier.focusRequester(focus).widthIn(max = 360.dp).fillMaxWidth(),
        )
        Button(onClick = { if (!onSubmit(value)) value = "" }, enabled = enabled && value.isNotEmpty(), modifier = Modifier.padding(top = 16.dp)) {
            Text("Valider")
        }
    }
}

fun encodePattern(p: List<Int>) = p.joinToString("-")

/**
 * 3x3 unlock pattern. [onComplete] returns whether the pattern was accepted; a rejected one
 * stays drawn in the error color until the next touch.
 */
@Composable
fun PatternPad(
    enabled: Boolean,
    error: Boolean,
    onComplete: (List<Int>) -> Boolean,
    onStart: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val selected = remember { mutableStateListOf<Int>() }
    val complete by rememberUpdatedState(onComplete)
    val start by rememberUpdatedState(onStart)
    var pointer by remember { mutableStateOf<Offset?>(null) }
    val haptics = LocalHapticFeedback.current
    val primary = MaterialTheme.colorScheme.primary
    val errorColor = MaterialTheme.colorScheme.error
    val idle = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)

    Box(modifier.aspectRatio(1f)) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val cell = size.width / 3f
                fun center(i: Int) = Offset((i % 3 + 0.5f) * cell, (i / 3 + 0.5f) * cell)
                fun hit(p: Offset): Int? = (0 until 9).firstOrNull { hypot(p.x - center(it).x, p.y - center(it).y) < cell * 0.3f }
                fun add(i: Int) {
                    if (i in selected) return
                    val last = selected.lastOrNull()
                    if (last != null) {
                        val (r1, c1) = last / 3 to last % 3
                        val (r2, c2) = i / 3 to i % 3
                        if (abs(r1 - r2) % 2 == 0 && abs(c1 - c2) % 2 == 0) {
                            val mid = ((r1 + r2) / 2) * 3 + (c1 + c2) / 2
                            if (mid !in selected) selected += mid
                        }
                    }
                    selected += i
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                detectDragGestures(
                    onDragStart = { p ->
                        selected.clear(); start()
                        pointer = p
                        hit(p)?.let(::add)
                    },
                    onDrag = { change, _ ->
                        pointer = change.position
                        hit(change.position)?.let(::add)
                    },
                    onDragEnd = {
                        pointer = null
                        val pattern = selected.toList()
                        if (pattern.isNotEmpty() && complete(pattern)) selected.clear()
                    },
                    onDragCancel = { pointer = null; selected.clear() },
                )
            },
        ) {
            val cell = size.width / 3f
            fun center(i: Int) = Offset((i % 3 + 0.5f) * cell, (i / 3 + 0.5f) * cell)
            val lineColor = if (error) errorColor else primary
            for (k in 1 until selected.size) {
                drawLine(lineColor.copy(alpha = 0.6f), center(selected[k - 1]), center(selected[k]), strokeWidth = 10f, cap = StrokeCap.Round)
            }
            val p = pointer
            if (p != null && selected.isNotEmpty()) drawLine(lineColor.copy(alpha = 0.4f), center(selected.last()), p, strokeWidth = 10f, cap = StrokeCap.Round)
            for (i in 0 until 9) {
                val on = i in selected
                drawCircle(if (on) lineColor else idle, radius = if (on) cell * 0.11f else cell * 0.07f, center = center(i))
                if (on) drawCircle(lineColor.copy(alpha = 0.18f), radius = cell * 0.24f, center = center(i))
            }
        }
    }
}

/** Two-step creation of a lock (choose type, enter twice). */
@Composable
fun LockSetupScreen(lock: LockManager, onDone: () -> Unit, onCancel: () -> Unit) {
    var type by remember { mutableStateOf<LockType?>(null) }
    var first by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var patternError by remember { mutableStateOf(false) }
    var resetKey by remember { mutableIntStateOf(0) }
    BackHandler { if (type != null) { type = null; first = null; message = null } else onCancel() }
    SecureWindow()

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth()) { TextButton(onClick = onCancel) { Text("Annuler") } }
            Icon(Icons.Filled.Lock, null, Modifier.size(44.dp).padding(top = 8.dp), tint = MaterialTheme.colorScheme.primary)
            Text("Créer un verrou", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp))
            when (val t = type) {
                null -> {
                    Text(
                        "Choisissez un schéma ou un mot de passe.",
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.widthIn(max = 420.dp)) {
                        ChoiceCard(Icons.Filled.Pattern, "Schéma", "Reliez au moins 4 points") { type = LockType.PATTERN }
                        ChoiceCard(Icons.Filled.Password, "Mot de passe ou code PIN", "Au moins 4 caractères") { type = LockType.PASSWORD }
                        val context = androidx.compose.ui.platform.LocalContext.current
                        val activity = LocalActivity.current as? FragmentActivity
                        if (DeviceAuth.isAvailable(context) && activity != null) {
                            ChoiceCard(Icons.Filled.Fingerprint, "Verrouillage du téléphone", "Empreinte, visage ou code du téléphone") {
                                DeviceAuth.authenticate(activity, onSuccess = { lock.useDeviceLock(); onDone() })
                            }
                        }
                    }
                }
                LockType.PATTERN -> {
                    Text(
                        message ?: if (first == null) "Dessinez un schéma" else "Dessinez à nouveau pour confirmer",
                        color = if (patternError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                    androidx.compose.runtime.key(resetKey) {
                        PatternPad(
                            enabled = true, error = patternError,
                            onStart = { patternError = false },
                            onComplete = { p ->
                                val code = encodePattern(p)
                                when {
                                    p.size < 4 -> { message = "Reliez au moins 4 points"; patternError = true; false }
                                    first == null -> { first = code; message = null; resetKey++; true }
                                    first == code -> { lock.set(LockType.PATTERN, code); onDone(); true }
                                    else -> { message = "Les schémas ne correspondent pas. Recommencez."; first = null; patternError = true; false }
                                }
                            },
                            modifier = Modifier.widthIn(max = 340.dp).fillMaxWidth(),
                        )
                    }
                }
                else -> {
                    Text(
                        message ?: if (first == null) "Choisissez un mot de passe" else "Confirmez le mot de passe",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                    androidx.compose.runtime.key(first) {
                        PasswordField(enabled = true, label = if (first == null) "Mot de passe" else "Confirmation") { v ->
                            when {
                                v.length < 4 -> { message = "Au moins 4 caractères"; false }
                                first == null -> { first = v; message = null; true }
                                first == v -> { lock.set(t, v); onDone(); true }
                                else -> { message = "Les mots de passe ne correspondent pas. Recommencez."; first = null; false }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoiceCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.padding(start = 16.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

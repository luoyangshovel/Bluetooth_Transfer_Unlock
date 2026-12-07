package app.bluetoothtransferunlock.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.bluetoothtransferunlock.R
import app.bluetoothtransferunlock.core.FeaturePrefs
import app.bluetoothtransferunlock.core.RemoteSettings
import app.bluetoothtransferunlock.core.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Settings app: Material 3 Expressive, dark/light follows the system (and the
 * dynamic palette on Android 12+).
 *
 * Two sections behind a bottom bar. "Settings" holds the four switches, all OFF
 * by default; turning one on is refused with a toast while its LSPosed scope is
 * unticked. "About" shows the version and the project home.
 */
class SettingsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BtuTheme {
                BtuApp()
            }
        }
    }
}

private data class Feature(val keys: List<String>, val titleRes: Int, val descRes: Int)

private val FEATURES = listOf(
    Feature(
        listOf(FeaturePrefs.KEY_RECEIVE),
        R.string.feature_receive_title,
        R.string.feature_receive_desc,
    ),
    // One switch, two switches underneath: the send unlock and the share-sheet row
    // are flipped together, so both scope entries (Bluetooth AND system) are required.
    Feature(
        listOf(FeaturePrefs.KEY_SEND, FeaturePrefs.KEY_SHARE_SHEET),
        R.string.feature_send_title,
        R.string.feature_send_desc,
    ),
    Feature(
        listOf(FeaturePrefs.KEY_DISCOVERABLE),
        R.string.feature_discoverable_title,
        R.string.feature_discoverable_desc,
    ),
)

/** One bottom-bar destination. */
private data class Section(val labelRes: Int, val iconRes: Int)

private val SECTIONS = listOf(
    Section(R.string.nav_settings, R.drawable.ic_nav_settings),
    Section(R.string.nav_about, R.drawable.ic_nav_about),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BtuTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (dark) darkColorScheme() else lightColorScheme()
    }
    // motionScheme: the springy Expressive motion. Without it the theme still
    // uses the standard specs and every control animates like plain Material 3.
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BtuApp() {
    val settings = remember { RemoteSettings.get() }
    // Bumped whenever the framework service binds or dies; rows then re-read
    // the remote preferences so a late bind fills the switches in.
    var revision by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        val listener = object : RemoteSettings.Listener {
            override fun onStateChanged() {
                revision++
            }
        }
        settings.addListener(listener)
        onDispose { settings.removeListener(listener) }
    }

    // rememberSaveable so the section survives rotation and process death.
    var section by rememberSaveable { mutableIntStateOf(0) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            NavigationBar {
                SECTIONS.forEachIndexed { index, item ->
                    NavigationBarItem(
                        selected = section == index,
                        onClick = { section = index },
                        icon = {
                            Icon(
                                painter = painterResource(item.iconRes),
                                contentDescription = null,
                            )
                        },
                        label = { Text(stringResource(item.labelRes)) },
                    )
                }
            }
        },
    ) { padding ->
        when (section) {
            0 -> SettingsSection(padding, settings, revision)
            else -> AboutSection(padding)
        }
    }
}

@Composable
private fun SettingsSection(
    padding: PaddingValues,
    settings: RemoteSettings,
    revision: Int,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(padding)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        FEATURES.forEach { feature ->
            FeatureRow(
                feature = feature,
                settings = settings,
                revision = revision,
            )
        }
    }
}

@Composable
private fun AboutSection(padding: PaddingValues) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // buildConfig is off, so read the version the same way the launcher does.
    val packageInfo = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
    }
    val versionName = packageInfo?.versionName ?: "?"
    @Suppress("DEPRECATION")
    val versionCode = packageInfo?.let {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode
        else it.versionCode.toLong()
    } ?: 0L
    val projectUrl = stringResource(R.string.about_project_url)
    val update by Updater.state.collectAsState()

    // Auto-check once per process: startup() also wipes the APK the previous run
    // left behind (finished or partial). The guard lives in Updater itself, so
    // tab switches - which dispose and recreate this section - neither re-check
    // nor delete a download that is running or already finished.
    LaunchedEffect(Unit) {
        scope.launch {
            withContext(Dispatchers.IO) { Updater.startup(context, versionCode, versionName) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(padding)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        ElevatedCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { openUrl(context, projectUrl) },
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
            ),
        ) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.about_project_title)) },
                supportingContent = { Text(projectUrl) },
            )
        }
        Spacer(Modifier.height(8.dp))
        // "Current version" card: the label first, the number below it.
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.about_version_title)) },
                supportingContent = { Text(versionName) },
            )
        }
        Spacer(Modifier.height(8.dp))
        UpdateCard(
            state = update,
            onCheck = {
                scope.launch {
                    withContext(Dispatchers.IO) { Updater.check(versionCode, versionName) }
                }
            },
            onDownload = { url ->
                scope.launch { withContext(Dispatchers.IO) { Updater.download(context, url) } }
            },
            onInstall = { file -> Updater.install(context, file) },
        )
    }
}

/**
 * The "latest version" card: the label on top, what the check found below it.
 * Every state names its own trailing action so the card is always tappable
 * except while a request is actually in flight.
 */
@Composable
private fun UpdateCard(
    state: Updater.State,
    onCheck: () -> Unit,
    onDownload: (String) -> Unit,
    onInstall: (File) -> Unit,
) {
    val context = LocalContext.current
    val busy = state is Updater.State.Checking || state is Updater.State.Downloading
    ElevatedCard(
        modifier = if (busy) {
            Modifier.fillMaxWidth()
        } else {
            Modifier
                .fillMaxWidth()
                .clickable {
                    when (val s = state) {
                        is Updater.State.Available -> onDownload(s.apkUrl)
                        is Updater.State.Downloaded -> onInstall(s.file)
                        Updater.State.NeedsPermission -> Updater.requestInstallPermission(context)
                        else -> onCheck()
                    }
                }
        },
    ) {
        when (state) {
            Updater.State.Checking -> ListItem(
                headlineContent = { Text(stringResource(R.string.update_latest_title)) },
                supportingContent = { Text(stringResource(R.string.update_checking)) },
            )

            is Updater.State.Downloading -> ListItem(
                headlineContent = { Text(stringResource(R.string.update_latest_title)) },
                supportingContent = {
                    Column {
                        LinearProgressIndicator(
                            progress = { state.percent / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(stringResource(R.string.update_progress, state.percent))
                    }
                },
            )

            is Updater.State.Downloaded -> ListItem(
                headlineContent = { Text(stringResource(R.string.update_latest_title)) },
                supportingContent = { Text(stringResource(R.string.update_ready)) },
            )

            Updater.State.NeedsPermission -> ListItem(
                headlineContent = { Text(stringResource(R.string.update_latest_title)) },
                supportingContent = { Text(stringResource(R.string.update_need_permission)) },
            )

            is Updater.State.Available -> ListItem(
                headlineContent = { Text(stringResource(R.string.update_latest_title)) },
                supportingContent = { Text(stringResource(R.string.update_available, state.version)) },
            )

            is Updater.State.UpToDate -> ListItem(
                headlineContent = { Text(stringResource(R.string.update_latest_title)) },
                supportingContent = { Text(stringResource(R.string.update_latest_value, state.version)) },
            )

            Updater.State.Failed -> ListItem(
                headlineContent = { Text(stringResource(R.string.update_latest_title)) },
                supportingContent = { Text(stringResource(R.string.update_failed)) },
            )

            Updater.State.Idle -> ListItem(
                headlineContent = { Text(stringResource(R.string.update_latest_title)) },
                supportingContent = { Text(stringResource(R.string.update_tap_check)) },
            )
        }
    }
}

private fun openUrl(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
        .onFailure {
            Toast.makeText(context, R.string.about_open_failed, Toast.LENGTH_SHORT).show()
        }
}

@Composable
private fun FeatureRow(
    feature: Feature,
    settings: RemoteSettings,
    revision: Int,
) {
    val context = LocalContext.current
    // Keyed on the revision so a late service bind refreshes the switches.
    // A merged feature reads as ON only when every key underneath is ON.
    var checked by remember(revision, feature) {
        mutableStateOf(feature.keys.all { settings.isEnabled(it) })
    }
    ListItem(
        headlineContent = { Text(stringResource(feature.titleRes)) },
        supportingContent = { Text(stringResource(feature.descRes)) },
        trailingContent = {
            Switch(
                modifier = Modifier.height(24.dp),
                checked = checked,
                onCheckedChange = { want ->
                    when {
                        // Not bound at all: nothing can be written, say so plainly.
                        !settings.isActivated() -> Toast.makeText(
                            context,
                            R.string.toast_not_activated,
                            Toast.LENGTH_LONG,
                        ).show()
                        // Bound, but a scope this feature needs is not ticked: refuse.
                        want && feature.keys.any { !settings.isScopeSatisfied(it) } -> {
                            val scopeNames = context.getString(R.string.scope_name_bluetooth) +
                                " + " + context.getString(R.string.scope_name_system)
                            Toast.makeText(
                                context,
                                context.getString(R.string.toast_scope_missing, scopeNames),
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                        // Write every key; flip the UI only if they all landed.
                        feature.keys.all { settings.setEnabled(it, want) } -> checked = want
                        else -> Toast.makeText(
                            context,
                            R.string.toast_not_activated,
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                },
                // Material 3 Expressive pairs the two states with a glyph inside the
                // thumb: a check when on, a cross when off.
                thumbContent = {
                    Icon(
                        imageVector = if (checked) Icons.Filled.Check else Icons.Filled.Close,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                },
            )
        },
    )
}

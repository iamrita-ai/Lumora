package com.serena.lumora.ui

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.serena.lumora.LumoraApplication
import com.serena.lumora.data.film.Seeder
import com.serena.lumora.ui.camera.CameraScreen
import com.serena.lumora.ui.camera.CameraVm
import com.serena.lumora.ui.discover.DiscoverScreen
import com.serena.lumora.ui.edit.EditRoute
import com.serena.lumora.ui.learn.LearnScreen
import com.serena.lumora.ui.library.LibraryScreen
import com.serena.lumora.ui.profiles.ProfilesScreen
import com.serena.lumora.ui.theme.BoneDim
import com.serena.lumora.ui.theme.Gold
import com.serena.lumora.ui.theme.Ink
import com.serena.lumora.ui.theme.Line
import com.serena.lumora.ui.theme.LumoraType

private enum class Tab(val label: String, val on: ImageVector, val off: ImageVector) {
    Camera("Camera", Icons.Filled.Build, Icons.Filled.Build),
    Discover("Discover", Icons.Filled.Search, Icons.Filled.Search),
    Library("Library", Icons.Filled.Star, Icons.Filled.Star),
    Profiles("Profiles", Icons.Filled.Person, Icons.Filled.Person),
    Learn("Learn", Icons.Filled.Home, Icons.Filled.Home),
}

@Composable
fun AppRoot() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as LumoraApplication
    val cameraVm = remember {
        CameraVm(app).also { vm ->
            app.cameraVm = vm
            vm.applyInitialSettings()
        }
    }
    LaunchedEffect(Unit) { Seeder.seedIfEmpty(app) }

    var tab by rememberSaveable { mutableStateOf(Tab.Camera) }
    var editSession by rememberSaveable { mutableStateOf<String?>(null) }
    var openProfileId by rememberSaveable { mutableStateOf(-1L) }

    Box(Modifier.fillMaxSize().background(Ink)) {
        val inEdit = editSession != null
        val inCamera = tab == Tab.Camera
        val showNav = !inEdit

        Column(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                AnimatedContent(
                    targetState = tab to inEdit,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "tabs"
                ) { (t, editing) ->
                    if (editing) {
                        val parts = editSession!!.split("|")
                        EditRoute(
                            uri = Uri.parse(parts[0]),
                            captureId = parts.getOrNull(1)?.toLongOrNull() ?: -1L,
                            onClose = { editSession = null }
                        )
                    } else when (t) {
                        Tab.Camera -> CameraScreen(
                            vm = cameraVm,
                            onOpenLibrary = { tab = Tab.Library },
                            onEdit = { uri, id -> editSession = "$uri|$id" },
                            onSeeDiscover = { tab = Tab.Discover }
                        )
                        Tab.Discover -> DiscoverScreen(
                            vm = cameraVm,
                            onOpenProfiles = { tab = Tab.Profiles }
                        )
                        Tab.Library -> LibraryScreen(
                            onEdit = { uri, id -> editSession = "$uri|$id" },
                            onNewShot = { tab = Tab.Camera }
                        )
                        Tab.Profiles -> ProfilesScreen(
                            initialProfileId = openProfileId,
                            onConsumedInitial = { openProfileId = -1L }
                        )
                        Tab.Learn -> LearnScreen(onTryCamera = { tab = Tab.Camera })
                    }
                }
                if (inCamera && !inEdit) {
                    // Camera has its own immersive layout; nav bar overlays the bottom.
                }
            }
            if (showNav) {
                LumoraBottomBar(current = tab, onSelect = { tab = it })
            }
        }
    }
}

@Composable
private fun LumoraBottomBar(current: Tab, onSelect: (Tab) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Ink)
            .navigationBarsPadding()
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Tab.entries.forEach { t ->
                val active = t == current
                Column(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelect(t) }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = if (active) t.on else t.off,
                        contentDescription = t.label,
                        tint = if (active) Gold else BoneDim,
                        modifier = Modifier.size(21.dp)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        t.label,
                        style = LumoraType.micro,
                        color = if (active) Gold else BoneDim
                    )
                }
            }
        }
    }
}

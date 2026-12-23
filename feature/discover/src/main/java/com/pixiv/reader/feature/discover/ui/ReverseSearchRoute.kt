package com.pixiv.reader.feature.discover.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.pixiv.reader.core.common.parse.ImageReverseSearch
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.discover.state.ReverseSearchViewModel
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReverseSearchRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    viewModel: ReverseSearchViewModel = hiltViewModel(),
) {
    val selectedImageUri by viewModel.selectedImageUri.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val hasSearched by viewModel.hasSearched.collectAsStateWithLifecycle()
    val matches by viewModel.matches.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val longRemaining by viewModel.longRemaining.collectAsStateWithLifecycle()
    val apiKey by viewModel.apiKey.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) viewModel.searchImage(uri)
    }

    fun launchPicker() {
        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    fun openExternal(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    ReverseSearchLayout(
        selected = !selectedImageUri.isNullOrBlank(),
        isLoading = isLoading,
        hasSearched = hasSearched,
        matches = matches,
        error = error,
        longRemaining = longRemaining,
        apiKey = apiKey,
        onSaveApiKey = viewModel::saveApiKey,
        onOpenIllust = onOpenIllust,
        onOpenUser = onOpenUser,
        onPickImage = ::launchPicker,
        onRetry = viewModel::retry,
        onBack = onBack,
        onOpenExternal = ::openExternal,
        engines = ImageReverseSearch.SAUCENAO_HOME to ImageReverseSearch.ASCII2D_HOME,
        percentage = { String.format(Locale.US, "%.1f%%", it) },
        image = { url, description, modifier ->
            AsyncImage(
                model = url ?: selectedImageUri?.let(Uri::parse),
                contentDescription = description,
                contentScale = ContentScale.Crop,
                modifier = modifier,
            )
        },
        snackbarHost = {
            NotificationHost(notificationHostState, modifier = Modifier.navigationBarsPadding())
        },
    )
}

package com.example.afrina.facecard.ui.camera

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.afrina.core.i18n.LocalAppLanguage
import com.example.afrina.core.model.AppLanguage
import com.example.afrina.facecard.model.PhotoCategory
import java.io.File

/**
 * Full CameraX + ActivityResult capture modal for FaceCard business photography.
 * - Handles runtime CAMERA permission gracefully (with zero-permission PickVisualMedia fallback).
 * - Supports live CameraX preview, capture, preview/retake, category selection, and captioning.
 * - Also offers system Camera Intent (ActivityResultContracts.TakePicture) fallback if CameraX
 *   binding is unavailable on an emulator or specific device configuration.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FaceCardCameraCaptureDialog(
    initialCategory: PhotoCategory,
    createTempCaptureTarget: () -> Pair<File, Uri>,
    onConfirmCapturedFile: (PhotoCategory, File, String) -> Unit,
    onConfirmPickedUri: (PhotoCategory, Uri, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf(initialCategory) }
    var caption by remember { mutableStateOf("") }
    var capturedFile by remember { mutableStateOf<File?>(null) }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var pendingSystemCameraFile by remember { mutableStateOf<File?>(null) }

    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) permissionDeniedOnce = true
    }

    val systemCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        if (success && pendingSystemCameraFile?.exists() == true) {
            capturedFile = pendingSystemCameraFile
            pickedUri = null
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            pickedUri = uri
            capturedFile = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (isFa) "ثبت تصویر کسب‌وکار (CameraX)" else "Business Photo Capture (CameraX)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = if (isFa) "بستن" else "Close",
                        )
                    }
                }

                // Category Chips
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PhotoCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(if (isFa) cat.labelFa else cat.labelEn) },
                        )
                    }
                }

                // Preview / Viewfinder Area
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        capturedFile != null -> {
                            AsyncImage(
                                model = capturedFile,
                                contentDescription = if (isFa) "پیش‌نمایش عکس" else "Captured preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        pickedUri != null -> {
                            AsyncImage(
                                model = pickedUri,
                                contentDescription = if (isFa) "پیش‌نمایش تصویر انتخابی" else "Picked photo preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        hasCameraPermission -> {
                            CameraXPreviewBox(
                                imageCapture = imageCapture,
                                lifecycleOwner = lifecycleOwner,
                                onError = { cameraError = it },
                            )
                        }
                        else -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(20.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CameraAlt,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(44.dp),
                                )
                                Text(
                                    text = if (permissionDeniedOnce) {
                                        if (isFa) {
                                            "دسترسی دوربین رد شد. می‌توانید مجدداً مجوز دهید یا از گالری بدون نیاز به مجوز (Photo Picker) تصویر انتخاب کنید."
                                        } else {
                                            "Camera permission was denied. Grant camera access or use the zero-permission Photo Picker."
                                        }
                                    } else {
                                        if (isFa) {
                                            "برای عکاسی از نمای بیرونی و داخلی کسب‌وکار، مجوز دوربین را تایید کنید."
                                        } else {
                                            "Grant camera permission to capture exterior and interior business photos."
                                        }
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Button(
                                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                    modifier = Modifier.testTag("grant_camera_permission_btn"),
                                ) {
                                    Text(if (isFa) "فعال‌سازی دوربین" else "Enable Camera")
                                }
                            }
                        }
                    }
                }

                cameraError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it },
                    label = { Text(if (isFa) "توضیح عکس (اختیاری)" else "Photo caption (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                // Action Row
                if (capturedFile != null || pickedUri != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                capturedFile?.delete()
                                capturedFile = null
                                pickedUri = null
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null)
                            Spacer(Modifier.size(6.dp))
                            Text(if (isFa) "عکاسی مجدد" else "Retake")
                        }
                        Button(
                            onClick = {
                                capturedFile?.let { file ->
                                    onConfirmCapturedFile(selectedCategory, file, caption)
                                } ?: pickedUri?.let { uri ->
                                    onConfirmPickedUri(selectedCategory, uri, caption)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("confirm_save_photo_btn"),
                        ) {
                            Icon(Icons.Outlined.Check, contentDescription = null)
                            Spacer(Modifier.size(6.dp))
                            Text(if (isFa) "ذخیره در گالری" else "Save to Gallery")
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (hasCameraPermission) {
                            Button(
                                onClick = {
                                    val (targetFile, _) = createTempCaptureTarget()
                                    val outputOpts = ImageCapture.OutputFileOptions.Builder(targetFile).build()
                                    imageCapture.takePicture(
                                        outputOpts,
                                        ContextCompat.getMainExecutor(context),
                                        object : ImageCapture.OnImageSavedCallback {
                                            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                                capturedFile = targetFile
                                                pickedUri = null
                                            }

                                            override fun onError(exception: ImageCaptureException) {
                                                cameraError = exception.message
                                            }
                                        },
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("shutter_capture_btn"),
                            ) {
                                Icon(Icons.Outlined.CameraAlt, contentDescription = null)
                                Spacer(Modifier.size(6.dp))
                                Text(if (isFa) "ثبت عکس" else "Capture")
                            }
                            OutlinedButton(
                                onClick = {
                                    val (targetFile, targetUri) = createTempCaptureTarget()
                                    pendingSystemCameraFile = targetFile
                                    systemCameraLauncher.launch(targetUri)
                                },
                            ) {
                                Text(if (isFa) "دوربین سیستم" else "System Cam")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.testTag("pick_visual_media_btn"),
                        ) {
                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                            Spacer(Modifier.size(6.dp))
                            Text(if (isFa) "گالری" else "Picker")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraXPreviewBox(
    imageCapture: ImageCapture,
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val previewView = remember { PreviewView(context) }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)
        var provider: ProcessCameraProvider? = null

        cameraProviderFuture.addListener({
            runCatching {
                provider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().apply {
                    surfaceProvider = previewView.surfaceProvider
                }
                provider?.unbindAll()
                provider?.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageCapture,
                )
            }.onFailure { err ->
                onError(err.localizedMessage ?: "CameraX initialization unavailable on this host.")
            }
        }, executor)

        onDispose {
            runCatching { provider?.unbindAll() }
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = Modifier
            .fillMaxSize()
            .height(260.dp),
    )
}

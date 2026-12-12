# AFRINA API Integration Guide

## Example: External Client Submitting Video Generation Job

```kotlin
val sdkClient = AfrinaSdkFactory(coreKernel).createClient(
    AfrinaSdkAppConfig(
        appId = "my_external_app",
        tenantNamespace = "customer_tenant",
        apiKey = "afrina_live_...",
    )
)

val result = sdkClient.generateVideo(
    actor = principal,
    request = VideoGenerationRequest(
        tenantNamespace = "customer_tenant",
        appId = "my_external_app",
        prompt = "Tehran business tower in a sunset timelapse",
        durationSeconds = 5,
        resolution = "1080p",
    )
)

if (result is SdkResult.Success) {
    println("Video generation succeeded: ${result.data.videoAsset?.storageUri}")
}
```

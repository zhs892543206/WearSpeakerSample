/*
 * Copyright 2021 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.example.android.wearable.speaker

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ConfirmationDialog
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.google.android.horologist.annotations.ExperimentalHorologistApi
import com.google.android.horologist.audio.ui.VolumeViewModel
import com.google.android.horologist.audio.ui.material3.VolumeScreen
import com.google.android.horologist.compose.material.AlertContent
import kotlinx.coroutines.launch

/**
 * The logic for the speaker sample.
 *
 * The stateful logic is kept by a [MainState].
 */
@OptIn(ExperimentalHorologistApi::class)
@Composable
fun SpeakerApp() {
    MaterialTheme {
        lateinit var requestPermissionLauncher: ManagedActivityResultLauncher<String, Boolean>

        val context = LocalContext.current
        val activity = context.findActivity()
        val scope = rememberCoroutineScope()

        // 创建音量视图模型实例
        val volumeViewModel: VolumeViewModel = viewModel(factory = VolumeViewModel.Factory)

        // 记忆一个滑动关闭导航控制器
        val navController = rememberSwipeDismissableNavController()

        val mainState = remember(activity) {
            MainState(
                activity = activity,
                requestPermission = {
                    requestPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            )
        }

        // 初始化权限请求启动器，用于请求权限并处理结果。即使权限选择的是仅本次允许。底端上滑杀死后其实还是没有重新提示，过了一会儿再启动才会提示。要么是退出后多久才会失效。要么软件没有真的被杀死
        requestPermissionLauncher = rememberLauncherForActivityResult(RequestPermission()) {
            // We ignore the direct result here, since we're going to check anyway.
            // 在协程中处理权限请求结果
            scope.launch {
                mainState.permissionResultReturned() // 通知主状态权限结果已返回
            }
        }

        // 获取当前生命周期拥有者
        val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
        // 创建应用脚手架布局
        AppScaffold {
            // Notify the state holder whenever we become stopped to reset the state
            // 当组件生命周期变化时执行副作用操作
            DisposableEffect(mainState, scope, lifecycleOwner) {
                // 创建生命周期观察者对象
                val lifecycleObserver = object : DefaultLifecycleObserver {
                    // 当生命周期到达停止状态时的回调
                    override fun onStop(owner: LifecycleOwner) {
                        super.onStop(owner)
                        // 在协程中调用主状态的停止方法
                        scope.launch { mainState.onStopped() }
                    }
                }

                // 将生命周期观察者添加到生命周期
                lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

                // 组件销毁时的清理操作
                onDispose {
                    // 从生命周期中移除观察者
                    lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
                }
            }
            // 创建滑动关闭导航宿主，设置导航控制器和起始目的地
            SwipeDismissableNavHost(navController = navController, startDestination = "speaker") {
                // 定义名为"speaker"的可导航组件
                composable("speaker") {
                    // 显示扬声器录音界面
                    SpeakerRecordingScreen(
                        playbackState = mainState.playbackState, // 传递播放状态
                        isPermissionDenied = mainState.isPermissionDenied, // 传递权限拒绝状态
                        recordingProgress = mainState.recordingProgress, // 传递录音进度
                        onMicClicked = { // 设置麦克风点击回调
                            scope.launch { // 在协程中启动
                                mainState.onMicClicked() // 调用主状态的麦克风点击处理方法
                            }
                        },
                        onPlayClicked = { // 设置播放点击回调
                            navController.navigate("player") // 导航到播放器页面
                        }
                    )

                    //当用户之前拒绝过某个权限请求时，前面设置了true。则显示警告内容
                    if (mainState.showPermissionRationale) {
                        // 显示权限说明对话框
                        AlertContent(
                            onOk = { // 确定按钮点击再次请求权限
                                requestPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) // 请求录音权限
                                mainState.showPermissionRationale = false // 隐藏权限说明
                            },
                            onCancel = { // 取消按钮点击回调
                                mainState.showPermissionRationale = false // 隐藏权限说明
                            },
                            title = stringResource( // 设置标题为字符串资源
                                id = R.string.rationale_for_microphone_permission // 权限说明字符串资源ID
                            )
                        )
                    }

                    // 显示确认对话框
                    ConfirmationDialog(
                        visible = mainState.showSpeakerNotSupported, // 根据主状态决定是否可见
                        onDismissRequest = { mainState.showSpeakerNotSupported = false }, // 关闭对话框时的回调
                        curvedText = null // 不使用弯曲文字
                    ) {
                        // 显示文本内容
                        Text(text = stringResource(id = R.string.no_speaker_supported)) // 显示扬声器不受支持的提示
                    }
                }
                // 定义名为"player"的可导航组件
                composable("player") {
                    // 显示扬声器播放界面
                    SpeakerPlayerScreen(
                        volumeViewModel = volumeViewModel, // 传递音量视图模型
                        onVolumeClick = { navController.navigate("volume") } // 设置音量点击回调，导航到音量页面
                    )
                }
                // 定义名为"volume"的可导航组件
                composable("volume") {
                    // 创建屏幕脚手架
                    ScreenScaffold {
                        // 显示音量控制界面
                        VolumeScreen(volumeViewModel = volumeViewModel) // 传递音量视图模型
                    }
                }
            }
        }
    }
}

/**
 * Find the closest Activity in a given Context.
 */
// 递归查找Context中最近的Activity的扩展函数
// 使用尾递归优化
tailrec fun Context.findActivity(): Activity =
    when (this) { // 根据Context类型进行匹配
        is Activity -> this // 如果本身就是Activity，直接返回
        is ContextWrapper -> baseContext.findActivity() // 如果是ContextWrapper，递归查找基础Context
        else -> throw IllegalStateException( // 如果都不是，抛出非法状态异常
            "findActivity should be called in the context of an Activity" // 异常信息：findActivity应该在Activity上下文中调用
        )
    }

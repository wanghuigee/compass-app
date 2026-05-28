# Compass · 安卓指南针

Kotlin + Jetpack Compose 实现的极简指南针 App。

## 功能

- 通过 `TYPE_ROTATION_VECTOR` 虚拟传感器读取方位角（已融合加速度计 / 磁力计 / 陀螺仪）
- 表盘 360° 刻度，每 30° 加粗，0° 红色高亮
- 中央红北灰南双指针
- 实时显示角度数字（0–359°）和 8 方向中文名（北/东北/.../西北）
- 跨 0°/360° 边界的最短路径动画过渡，转动不会"绕一圈"
- 低通滤波让指针不抖
- **状态条**：精度指示灯（高/中/低/不可用）+ 磁场强度数值 (μT)
- **校准提示**：精度过低或附近有磁干扰时，自动弹出 8 字摇晃动画
- **横竖屏自适应**：竖屏自上而下排列，横屏左右分栏；屏幕旋转后传感器坐标系会自动重新映射

## 运行

1. 用 **Android Studio Koala (2024.1) 或更新版本** 打开 `E:\ideaProjects\compass-app`。
2. 第一次打开时 IDE 会：
   - 提示生成 / 下载 Gradle Wrapper（接受即可）
   - 提示同步 SDK，按需安装 Android 14 (API 34) 平台
3. 把 Android 手机连上电脑，开启 USB 调试，点击 ▶ 运行。

> 真机才有磁场传感器。模拟器默认没有，无法看到指针转动。

## 关键文件

| 路径 | 作用 |
|------|------|
| `app/src/main/java/.../MainActivity.kt`   | UI 入口 + Compose 表盘 / 指针绘制 |
| `app/src/main/java/.../CompassSensor.kt`  | `rememberCompassAzimuth()` —— 把传感器封装成 Compose `State<Float>` |
| `app/src/main/java/.../ui/theme/Theme.kt` | Material3 配色 |
| `app/src/main/AndroidManifest.xml`        | 声明所需的磁场传感器特性 |

## 用 GitHub Actions 云端构建 APK

本机没有 Android 工具链时，最省事的方式是把项目推到 GitHub，让云端帮你出 APK。

### 一次性准备

```powershell
cd E:\ideaProjects\compass-app
git init
git add .
git commit -m "Initial commit: compass app"
# 在 GitHub 上新建一个空仓库 compass-app（不要勾选 README/.gitignore）
git remote add origin https://github.com/<你的用户名>/compass-app.git
git branch -M main
git push -u origin main
```

push 完成后，GitHub 仓库的 **Actions** 标签页会出现一次名为 *Build Debug APK* 的运行，
大约 3–5 分钟跑完。

### 下载 APK

1. 打开仓库 → **Actions** → 点击最新一次成功的运行
2. 滚到底部 **Artifacts** 区域
3. 下载 `compass-debug-apk.zip`，解压得到 `app-debug.apk`
4. 把 APK 传到手机（USB / 微信文件传输 / 邮件），点击安装即可

### 后续每次改动

每次 `git push` 都会自动重新构建一份新 APK。
也可以在 Actions 页面点 **Run workflow** 手动触发。

> 工作流文件在 `.github/workflows/build-apk.yml`，可按需调整。
> 这里产出的是 **debug 签名** 的 APK，安装时手机会提示"未知来源"，正常允许即可。
> 想要 release 签名的 APK，需要在 GitHub Secrets 里放 keystore，再加一个 `assembleRelease` 步骤——需要时告诉我。

## 版本

- Android Gradle Plugin 8.5.2
- Kotlin 2.0.20（含 Compose Compiler Plugin）
- Compose BOM 2024.08
- Gradle 8.7
- minSdk 24 / targetSdk 34

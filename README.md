# 归片 · RollPort

把尼康相机里的照片带到 Android 手机上。按拍摄日期找回那一天，选好照片，保存 JPG、成对的 JPG 与 NEF，或一份带签名的柔焦相框图。

[下载 Android 版](https://github.com/gc9335/RollPort/releases/latest) · [观看 60 秒介绍片](https://github.com/gc9335/RollPort/releases/download/v0.3.9/RollPort-0.3.9-demo.mp4) · [连接与使用指南](docs/guide.md)

[![归片 0.3.9 · 从尼康，到手机。点击观看介绍片](docs/preview.jpg)](https://github.com/gc9335/RollPort/releases/download/v0.3.9/RollPort-0.3.9-demo.mp4)

## 从相机到相册

- **选机身**　轻点连接页相机上方的型号，可在全画幅、APS-C 和电影机中选取机身。归片会记住选择，连接后优先显示相机实际报告的已识别型号。
- **找照片**　按月看封面，按日点日期聚焦当天。各视图独立记住浏览位置，双击当前标签回到顶部。双指调整照片大小，在相册设置中切换等大网格和拼图墙。
- **翻日历**　上拉底部照片展开当天，左右滑动跳到相邻的拍摄日。缩略图按拍摄方向等比铺满，点开照片查看完整构图。
- **选原片**　同一次拍摄的 JPG 与 NEF 合并展示。轻点或拖选多张，默认保存相机生成的 JPG，也可连同对应 NEF 一起保存。
- **加边框**　查看 EXIF、选择参数和签名，预览柔焦边框，单张或批量导出 JPG 副本。相机中的文件保持原样。
- **接着看**　优先加载当前视野，空闲时补齐缩略图。重新连接会核对目录并复用缓存。可在相册设置中更改保存位置。

![月份封面、拍摄日历、批量选择和柔焦相框](docs/interface.jpg)

## 安装与连接

支持 Android 10 及以上版本。下载[最新发布页](https://github.com/gc9335/RollPort/releases/latest)中的 APK 即可安装。使用同一签名的公开发行版可以覆盖升级。自行构建的调试包与公开发行包使用不同签名。

| 连接方式 | 准备工作 | 能力 |
| --- | --- | --- |
| Wi-Fi · AP | 手机加入相机的 Wi-Fi 热点 | 浏览、预览、保存 |
| Wi-Fi · STA | 相机和手机使用同一网络，或让相机加入手机热点。在相机的「连接到计算机」中开始配对 | 配对、浏览、预览、保存 |
| USB | 用数据线连接支持 OTG 的手机，授权访问相机 | 通过 Android MTP 读取照片 |
| 蓝牙 | 打开相机配对界面，允许查找附近设备 | 发现设备和检测 GATT 连接。传图需切到 Wi-Fi 或 USB |

### 机型与验证范围

| 类别 | 连接页可选机身 |
| --- | --- |
| 全画幅 | Z 9、Z 8、Z 7II、Z 7、Z 6III、Z 6II、Z 6、Z 5IIC、Z 5II、Z 5、Z f |
| APS-C | Z 70、Z 50II、Z 50、Z 30、Z fc |
| 电影机 | ZR |

Z 30 已有 Wi-Fi 实机联调记录。其余型号已提供机身选择和名称识别，传输兼容性有待各型号实测。不同固件、存储卡和网络配置可能影响结果。机身选择用于界面展示，传输流程依据相机实际报告的能力。

## 数据与隐私

归片无需注册，直接与相机通信。应用不会把照片、签名或相机目录上传至云端。缩略图缓存在应用私有目录，按需增长至约 2 GiB。已导出的照片保存在手机的 `Pictures/RollPort` 或自行授权的目录中。分享原片前请留意照片自带的 EXIF 和位置信息。

## 从源码运行

需要 JDK 17、Android SDK 34 和可用的 Android SDK 路径。仓库包含 Gradle 8.7 Wrapper。

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Windows 上可用 `gradlew.bat` 执行同一组任务。调试 APK 输出到 `app/build/outputs/apk/debug/`。执行 `:app:assembleRelease` 得到未签名的优化安装包，分发前需要自行签名。

没有相机也可以[使用模拟相机测试](docs/guide.md#模拟相机)。介绍片使用正式版应用录屏、模拟相机与[公开样片](docs/photographs.md)。拍摄参数和日期用于演示，片中操作时长不代表实际传输速度。

## 许可与致谢

项目源码使用 [MIT 许可证](LICENSE)。允许商用和修改，分发软件副本或实质部分时需保留版权与许可声明。字体、构建工具和演示素材见[第三方说明](docs/credits.md)。

归片是独立开发的应用，与尼康没有隶属或背书关系。Nikon、NIKKOR 和各型号名称归相应权利人所有。

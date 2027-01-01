<h1 align="center">归片 RollPort</h1>

<p align="center"><strong>尼康相机拍完，安卓手机选片。</strong><br>想马上分享，就收直出的 JPG。想留着精修，随时补齐 NEF 原片。</p>

<p align="center">
  <a href="https://github.com/gc9335/RollPort/releases/download/v0.4.2/RollPort-0.4.2.apk"><img src="docs/home/download.svg" width="165" alt="下载归片 RollPort 0.4.2 APK"></a>&nbsp;
  <a href="docs/guide.md"><img src="docs/home/guide.svg" width="165" alt="打开归片使用指南"></a>
</p>

<p align="center">
  <a href="https://github.com/gc9335/RollPort/releases/tag/v0.4.2">0.4.2 更新内容</a>　·　Android 10 及以上　·　<a href="LICENSE">MIT 开源</a>
</p>

<p align="center">
  <a href="docs/screenshots/wifi.png"><img src="docs/screenshots/wifi.png" width="31%" alt="选择 Nikon Z 30，通过相机热点或局域网连接"></a>&nbsp;
  <a href="docs/screenshots/mosaic.png"><img src="docs/screenshots/mosaic.png" width="31%" alt="拼图墙以不同大小展示同一天的照片，保留拍摄顺序"></a>&nbsp;
  <a href="docs/screenshots/frame.png"><img src="docs/screenshots/frame.png" width="31%" alt="在柔焦相框里预览 4:5 画幅、照片参数和 RollPort 手写签名"></a>
</p>

**一次快门，一格照片。** 同一张照片的 JPG 和 NEF（尼康 RAW 原片）共用一张缩略图。可以先浏览存储卡，挑中再传，也可以开启边拍边传。无需注册，照片在相机和手机之间传输，归片不会改写或删除卡上的原片。

[连接相机](#连接相机)　·　[边拍边传](#边拍边传与原片补存)　·　[相册与日历](#按拍摄日期找照片)　·　[筛选与选片](#筛选与选片)　·　[水印与签名](#水印与签名)　·　[偏好设置](#偏好设置)　·　[自行构建](#从源码运行)

## 边拍边传与原片补存

在相册左下角点齿轮，打开 **边拍边传**。选好格式，点「开始接收」。相册标题旁会显示正在接收的格式，轻点标记就能切换或停止。

<p align="center">
  <a href="docs/screenshots/settings.png"><img src="docs/screenshots/settings.png" width="31%" alt="独立设置页的相机操作、默认格式、保存位置与传输开关"></a>&nbsp;
  <a href="docs/screenshots/live.png"><img src="docs/screenshots/live.png" width="31%" alt="在边拍边传中选中 JPG + NEF，先接收 JPG 再补齐该批原片"></a>&nbsp;
  <a href="docs/screenshots/nef.png"><img src="docs/screenshots/nef.png" width="31%" alt="整卡共 7 张 NEF，已保存 1 张，待补 6 张"></a>
</p>

| 你想怎么传 | 在归片里这样做 |
| --- | --- |
| 现场先拿到 JPG | 选 **JPG**。只接收开启后新增的照片，保存相机直出文件，不二次压缩。 |
| 每张都要留 RAW | 选 **JPG + NEF**。每批先收完 JPG，再收这一批全部可用的 NEF。只拍了 RAW 的照片也会保留。 |
| 只带走选中的几张 | 点「选择」后拖过照片，下载栏会显示张数和大小。想整天或整月带走，在日期标题或月详情点「全选」。 |
| 之前只传了 JPG | 打开 **设置 → 补存全部 NEF**。归片会检查整张卡，跳过已由归片保存到当前目录且可核对的原片。即使只看某一天，补存也覆盖其他日期。 |
| 传到一半断线 | 已完成的文件保留。重新连接并核对后，重试剩余文件。中断的单个文件会从头读取。 |

图中这张卡有 7 份 NEF，手机已存 1 份，所以只需再传 6 份。确认前可以看到总大小和保存目录。

> 边拍边传只在本次连接生效。机身需要支持连接期间继续拍照，并向当前连接提供新增文件。建议先拍一张确认。已有照片可手动选择或整卡补存。

## 按拍摄日期找照片

只记得拍摄月份，就从封面找。还记得具体哪天，就打开右下角的拍摄日历。

<p align="center">
  <a href="docs/screenshots/months.png"><img src="docs/screenshots/months.png" width="31%" alt="每月一张封面，左下角显示月份、年份和照片数"></a>&nbsp;
  <a href="docs/screenshots/calendar.png"><img src="docs/screenshots/calendar.png" width="31%" alt="上拉拍摄日历，展开 12 月 24 日的 12 张照片"></a>&nbsp;
  <a href="docs/screenshots/album.png"><img src="docs/screenshots/album.png" width="31%" alt="按日相册中同一张照片的 JPG 和 NEF 合在一格，四连拍折叠为一张封面"></a>
</p>

- **按月**　点封面后只显示这个月的照片。返回就能继续翻其他月份。
- **按日**　点日期标题，只看那一天。按住相册最右侧上下拖动可以快速跳到另一个日期。
- **拍摄日历**　有照片的日期会展开一叠小图，优先挑选画面有差别的照片。长按日期预览，上拉底部面板展开，左右滑动切到相邻的拍摄日，自动跳过空白日期。
- **网格与拼图墙**　双指连续缩放，松手后保留比例和拍摄顺序。日历下方也会跟随布局。竖拍缩略图按可读到的方向信息转正，点开看完整构图。

左右滑动可以切换「全部」「按月」「按日」。三种视图各自记住浏览位置，双击当前标签回到顶部。

## 筛选与选片

点相册顶部的放大镜，输入文件名片段或拍摄日期。例如，输入 `2026-12-24`，再选「未保存」和「JPG + NEF」，就能找到当天还没传到手机的双格式照片。

<p align="center">
  <a href="docs/screenshots/search.png"><img src="docs/screenshots/search.png" width="31%" alt="同时使用未保存与 JPG + NEF 两个筛选条件，得到 6 张照片"></a>&nbsp;
  <a href="docs/screenshots/filmstrip.png"><img src="docs/screenshots/filmstrip.png" width="31%" alt="展开大图顶部的胶片带，在相邻照片间切换"></a>&nbsp;
  <a href="docs/screenshots/batch.png"><img src="docs/screenshots/batch.png" width="31%" alt="选中一组四连拍，下载前查看格式、总张数和大小"></a>
</p>

| 操作 | 用法 |
| --- | --- |
| 找出漏传的文件 | 按「未保存」「部分保存」「已存齐」筛选，还可以限定「仅 JPG」「JPG + NEF」「仅 NEF」。选「部分保存」可以找出只存了一份的照片。 |
| 挑出连拍里最好的一张 | 归片根据拍摄时间、序号和目录判断连拍，至少三张才会折叠。点封面展开，点角标收起。直接勾选封面会选中整组。 |
| 比较相邻画面 | 点大图顶部的序号展开胶片带，轻点缩略图换片。双击或双指放大，检查焦点和细节。 |
| 一次选中好几排 | 长按后拖动，停在边缘会自动滚屏。原路拖回可以撤销刚才的范围，从已选照片起拖可以批量取消。 |

横过手机，左边看完整构图，右边核对机型、焦距、光圈、快门和 ISO。确认后选「JPG」或「JPG + NEF」，也能直接用系统分享菜单发送 JPG。

<p align="center">
  <a href="docs/screenshots/landscape.png"><img src="docs/screenshots/landscape.png" width="96%" alt="横屏时左边显示照片，右边核对焦距、光圈、快门、ISO 并选择一起保存"></a>
</p>

## 水印与签名

在单张预览或多选下载栏点 **水印**。归片会用照片本身生成虚化背景，清晰的主体留在中间。可以调画幅、边距和模糊程度，预览后再保存或分享。

<p align="center">
  <a href="docs/screenshots/metadata.png"><img src="docs/screenshots/metadata.png" width="36%" alt="自由勾选机型、镜头、焦距、光圈、快门、ISO 与时间"></a>&nbsp;
  <a href="docs/screenshots/signature.png"><img src="docs/screenshots/signature.png" width="36%" alt="用 RollPort 示例签名比较不同手写字体"></a>
</p>

- **拍摄参数**　机型、镜头、焦距、光圈、快门、ISO 和时间默认全选，可逐项关闭。文件里缺少的参数会自动略过。
- **个人签名**　点「签名 → 新增签名」，把名字和字体保存在手机上。内置七种中英文字体，可保留多套签名，随时切换。
- **批量出图**　一次设置可用于多张照片。水印图另存为 JPG，随选项一起保存的 NEF 保持原样。已在手机里的照片也能从「设置 → 本地照片加水印」打开。

## 偏好设置

连接页和相册的左下角都能打开设置。可以预先选好默认下载格式、保存目录和下次打开相册的视图。默认目录是 `Pictures/RollPort`，也可以用系统文件选择器指定其他目录。

<details>
<summary><strong>查看相册布局、预读和动效开关</strong></summary>

| 在设置中 | 可调整的选项 |
| --- | --- |
| 传输与保存 | 默认 JPG 或 JPG + NEF、保存位置、自动连接相机热点、传输时保持亮屏 |
| 相册显示 | 等大网格或拼图墙、大图到一览四种密度预设、默认视图、折叠连拍、右侧时间轴、大图预读 JPG 原片 |
| 手势与动效 | 缩放振动、减少动态效果。系统关闭动画时，归片跟随系统。 |

<p align="center">
  <a href="docs/screenshots/preferences.png"><img src="docs/screenshots/preferences.png" width="330" alt="相册布局、默认视图、时间轴、缩放振动与减少动态效果"></a>
</p>

</details>

## 连接相机

**Wi-Fi 和 USB 用来传图，蓝牙用于发现和连接检测。** 目前有实机联调记录的是 Nikon Z 30 的两种 Wi-Fi 方式。

在 Android 10 及以上的手机上安装 [0.4.2 APK](https://github.com/gc9335/RollPort/releases/download/v0.4.2/RollPort-0.4.2.apk)，可用 [SHA-256 校验文件](https://github.com/gc9335/RollPort/releases/download/v0.4.2/SHA256SUMS.txt)核对下载文件。打开归片，点相机上方的型号选择机身。第一次用 Wi-Fi 连接 Z 30，先看**谁开热点**。

| 使用场景 | 相机上怎么做 | 归片里怎么选 |
| --- | --- | --- |
| **相机开热点** | 在「连接至智能设备」里建立 Wi-Fi 连接，手机加入相机热点。提示无互联网时保持连接。 | 选「Wi-Fi → 热点 AP → 连接相机」。之后归片在前台识别并核对机身后可自动打开相册。 |
| **手机开热点，或共用路由器** | 在「连接到计算机」中创建网络配置，加入同一网络。拿到 IP 后按 OK 进入配对。 | 选「Wi-Fi → 局域网 STA → 连接相机」。按提示完成配对，找不到时可手动输入机身显示的 IPv4。 |
| **USB 数据线** | 用支持传输的数据线连接支持 OTG 的手机，开机并授权访问。 | 选「USB」，通过 Android MTP 读取照片。实机兼容性仍需更多验证。 |
| **蓝牙检测** | 打开机身蓝牙配对界面，允许手机查找附近设备。 | 选「蓝牙」扫描和检测连接。下载照片请切换到 Wi-Fi 或 USB。 |

<details>
<summary><strong>展开查看 17 款可选机身和实测范围</strong></summary>

| 系列 | 连接页可选型号 |
| --- | --- |
| 全画幅 | Z 9、Z 8、Z 7II、Z 7、Z 6III、Z 6II、Z 6、Z 5IIC、Z 5II、Z 5、Z f |
| APS-C | Z 70、Z 50II、Z 50、Z 30、Z fc |
| 电影机 | ZR |

除 Z 30 外，其他机型提供插图、选择和型号识别，传输兼容性待各机型验证。归片记住上次选择，连上后优先显示识别到的实际型号。可用功能取决于机身报告的能力。

</details>

<details>
<summary><strong>连不上，或切回应用后断开了？</strong></summary>

1. 先确认相机还醒着，并退出其他正在占用相机连接的应用。使用 STA 时，机身显示「IP 地址配置完成」后还要按一次 OK。
2. 首次配对按机身提示完成确认。归片会在相同网段优先尝试上次的地址，再核对机身身份。换了网络或 IP 时可以重新输入。
3. 连接后可从系统通知回到相册或断开。Wi-Fi 短时掉线时，归片会尝试重连原机身。相机休眠、热点关闭和系统省电都可能打断连接。从最近任务划掉应用会断开。
4. 在「设置 → 连接日志」查看连接状态与缓存占用。[反馈问题](https://github.com/gc9335/RollPort/issues)时请附机型、连接方式、Android 版本和复现步骤，遮住设备标识、地址与私人照片。

[完整连接步骤与常见情况](docs/guide.md#在相机和手机上连接)

</details>

## 缓存与原片

**再打开相册时，先用已有缩略图。** 归片核对相机和目录后复用缓存，优先加载正在浏览的区域，空闲时逐张补齐其他日期的预览。双格式照片共用一份缩略图。按日聚焦或放大看图时，再按需加载更多细节。

**看预览和保存原片分开。** STA 模式下，机身没有提供合适的大图时，归片会尝试读取配对 NEF 内嵌的预览。Wi-Fi 传输使用 PTP/IP，按机身响应调整分段大小。导出水印 JPG 时，手机可以同时接收对应 NEF。实际速度取决于机身、存储卡、无线网络和目标目录。

**缩略图按需占空间，上限 2 GiB。** 索引和临时大图另计。可在「设置 → 连接日志」查看缓存用量。原片分享前，建议检查 EXIF 中是否包含位置等个人信息。

[缓存与传输细节](docs/guide.md#缓存与传输) · [后台连接](docs/guide.md#后台连接) · [技术参考](docs/guide.md#技术参考)

## 从源码运行

准备 JDK 17 和 Android SDK 34。仓库自带 Gradle 8.7 Wrapper。

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Windows 使用 `gradlew.bat` 执行相同任务。调试 APK 位于 `app/build/outputs/apk/debug/`。公开发行版可以用相同签名的新版覆盖升级。调试包使用不同签名，`:app:assembleRelease` 生成的未签名安装包需要自行签名。

没有相机也可以[在模拟器中试用](docs/guide.md#模拟相机)。仓库附带 [Python 模拟相机](tools/mock_camera.py)，可测试照片配对、目录更新和中断处理。

## 许可与致谢

源码采用 [MIT 许可证](LICENSE)，允许商用和修改，分发副本或实质部分时须保留版权与许可声明。字体、工具、机身插图和演示素材详见[第三方说明](docs/credits.md)。

本页截图来自归片 0.4.2 正式版，使用独立 Android 模拟器、模拟相机和[已署名的公开摄影作品](docs/photographs.md)。文件名、日期、拍摄参数和双格式配对用于演示。[早期 60 秒视频](https://github.com/gc9335/RollPort/releases/download/v0.3.9/RollPort-0.3.9-demo.mp4)展示的是 0.3.9。

归片是独立开发的应用，与尼康没有隶属或背书关系。

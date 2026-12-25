# PrismKinetic

**Minecraft 1.21.1 · NeoForge 21.1.250 · Java 21 · LGPL-3.0-or-later**

PrismKinetic couples a budgeted world-space renderer to a procedural skeletal motion library. Sample an actor's pose, read the live weapon sockets and publish the sweep in the same draw. Everything runs on the client. No entity registration, gameplay rules, network protocol or content pack is required.

PrismKinetic 是一个客户端特效与骨骼运动库。渲染实体时，可以先解算姿态，再读取武器两端的世界坐标，直接绘制与动作同步的刀光。无需注册实体、添加玩法、同步专用网络包或安装整合包。

## Try it / 快速预览

Build with JDK 21. Use `./gradlew` on Linux and macOS. Once Gradle has cached all dependencies, add `--offline`. Copy `build/libs/prismkinetic-0.7.0.jar` to your NeoForge client's `mods/`. In a world, type `/prismkinetic` to see the current tier and renderer state.

使用 JDK 21 构建。首次构建需要下载依赖，缓存完整后可加 `--offline`。把上述 JAR 放入 NeoForge 客户端的 `mods/`，进入世界后输入 `/prismkinetic` 查看档位与渲染器状态。

```powershell
.\gradlew.bat --no-daemon --max-workers=1 clean test jar
```

| Client command / 客户端命令 | Result / 预览 |
| --- | --- |
| `/prismkinetic sweep` | Wireframe mannequin with a socket-driven cut / 线框人形挥刀与骨骼扫带 |
| `/prismkinetic beam` · `/prismkinetic clash` | Single beam or opposing beams / 单束和对波 |
| `/prismkinetic dome` | Layered energy shell / 能量穹顶 |
| `/prismkinetic fracture` | Aim at nearby ground to trace collision surfaces / 瞄准近处地面预览裂纹和碎块 |
| `/prismkinetic demo` | Hit tracks from the packaged JSON / 执行示例 JSON 的命中轨道 |
| `/prismkinetic impact` | Brief high-contrast flash / 短时高对比闪光 |
| `/prismkinetic diagnostics` | Toggle frame timings, draw counts and resource estimates / 切换耗时、绘制次数和资源估算 |

**Flash sensitivity / 闪光提示** Set `impact=false` in `config/prismkinetic-prism.properties` to disable impact flashes. Reload resources with F3+T. 如需关闭冲击闪光，请将该选项设为 `false`，然后按 F3+T 重载。

## Integration / 依赖接入

The repository provides a Gradle Maven publication. Run `./gradlew publishToMavenLocal` here first. The following examples use your local Maven repository. For teams, publish the same coordinates to your own repository. No public Maven registry is assumed.

先在本仓库运行 `./gradlew publishToMavenLocal`。下面的示例从本地 Maven 仓库解析依赖，团队也可将相同坐标发布到自己的仓库。开发环境需要自行提供 Minecraft 与 NeoForge，分发时请将本库作为独立模组安装。

```groovy
// Consumer build.gradle, in a NeoForge project
repositories { mavenLocal() }
dependencies {
    implementation 'io.github.emoltzi.prismkinetic:prismkinetic:0.7.0'
}
```

```xml
<dependency>
  <groupId>io.github.emoltzi.prismkinetic</groupId>
  <artifactId>prismkinetic</artifactId>
  <version>0.7.0</version>
</dependency>
```

```toml
# Consumer META-INF/neoforge.mods.toml
[[dependencies.examplemod]]
modId="prismkinetic"
type="required"
versionRange="[0.7.0,0.8)"
ordering="AFTER"
side="CLIENT"
```

Keep all references behind a client-only entry point. Send your own gameplay events to the client and call the API on its main thread. 所有入口应放在客户端专用类中。联网事件由调用方同步，并在客户端主线程触发。

## API quickstart / API 快速上手

```java
import io.github.emoltzi.prismkinetic.client.PrismApi;
import net.minecraft.world.phys.Vec3;

// World coordinates in blocks, RGB colors. 世界坐标单位为方块。
PrismApi.beam(start, end, 0x58eeff);
PrismApi.clash(start, end);
PrismApi.fracture(ground, 0xff8740);
PrismApi.dome(center, 3.0, 0x896fff);
PrismApi.impact(center, 0xff9922);
PrismApi.freeze(actor.getId(), 55);
PrismApi.play("prismkinetic:demo", "confirmed_hit", ground, new Vec3(0, 1, 0), 42L);

// Inside the entity renderer, once per draw. 每帧传入刀根和刀尖，换招时更换 swingId。
PrismApi.sweep(actor, swingId, bladeRoot, bladeTip, 0x88eeff);
```

`freeze` pauses the actor's trail and `poseMillis(id)`. Use this clock for any additional animation that must freeze. The cue clock keeps impacts and particles advancing. 顿帧只冻结指定实体的轨迹与动作钟，额外动画可以读取 `poseMillis(id)`。冲击和粒子仍沿提示钟推进。

### Kinetic

```java
import io.github.emoltzi.prismkinetic.client.geo.*;
import net.minecraft.resources.ResourceLocation;
import java.util.Map;

// Bake once per resource generation. 每次资源重载后重新烘焙。
var rig = BedrockGeoLoader.load(resources,
    ResourceLocation.parse("prismkinetic:geo/demo_fighter.geo.json"));
var solver = KineticPoseSolver.bind(KineticRigSpec.HUMANOID, rig, Map.of());
var history = rig.new History(); // one per actor / 每个实体各持一份

// Each draw. age is in ticks including partial, yaw in degrees.
history.flight.sample(age, airborne, x, y, z, yaw);
float phase = history.travel(x, z, yaw, age, scale);
var frame = new KineticFrame(KineticFrame.State.ATTACK_HEAVY, attackTick, 18, 0, 0);
solver.sample(history, frame, age, phase, history.speed(), partial);
model.pushPose();
try {
    history.place(model);
    var tip = rig.worldSocket(model, rig.path("right_socket"), origin, 0, 0, -1.375f);
    var grip = rig.worldSocket(model, rig.path("right_socket"), origin, 0, 0, 0);
    PrismApi.sweep(actor, swingId, grip, tip, 0x77ffff);
} finally {
    model.popPose();
}
```

Use a model-to-world `PoseStack` relative to the double-precision `origin`, without camera rotation. Apply the same placement to the draw stack before `rig.render(...)`. Bedrock binds in pixels with Y up. Baked offsets are blocks with X and Y inverted. See [DemoFighter](src/main/java/io/github/emoltzi/prismkinetic/client/DemoFighter.java) for a complete draw loop.

传给挂点的矩阵栈表示相对双精度 `origin` 的模型到世界变换，不含相机旋转。实际绘制前也需在绘制栈上调用 `history.place`。Bedrock 原始坐标使用像素，Y 向上。烘焙后偏移用方块表示，X、Y 反向。共享骨架时，请在采样下一个实体前完成当前实体的挂点读取与绘制。

* Negative ticks wind up. Tick zero makes contact. The final constructor arguments are remaining recoil and stagger ticks, with optional hit bearing in radians. 负刻蓄力，零刻命中，后续参数是剩余受击刻数、硬直刻数和可选来袭方位弧度。
* Match the [demo hierarchy](src/main/resources/assets/prismkinetic/geo/demo_fighter.geo.json) for the full biped chain. Override `KineticRigSpec.style`, `leftHanded`, `toePressure`, `contact` or `clips`. Bind a library returned by `BedrockAnimationLoader.load` with aliases such as `Map.of("idle", "animation.example.rest")`. 任意客户端实体都可接入。完整双足解算需要相应关节层级，可通过上述接口调整招式、惯用手、前掌压力、接触相位及动作别名。
* `Expression.at(health, max, state)` selects a calm or angry face and the damage tier strictly below 75%, 50% or 25%. Load an atlas layout via `rig.expressions(reader)`, then call `renderPass` for base and replacement textures with `patch=false` and `true`. 表情随攻击与血量切换。基础与替换材质分两次绘制，可同步应用于发光层。

## Data-driven effects / 数据驱动特效

Put `example:burst` in `assets/example/prismkinetic/vfx/burst.json`. Models resolve to `assets/example/geo/<model>.geo.json`. Read the [example](src/main/resources/assets/prismkinetic/vfx/demo.json) and [JSON Schema](schema/effect.schema.json). A named file replaces a registered default on reload. Invalid reloads retain the last complete generation.

外部资源使用以上命名空间与路径，内置示例位于 `assets/prismkinetic/vfx/`。运行时额外校验 64 KiB 上限、重复键、完整父链、挂点间距、时间窗与各档成本。文件可覆盖代码注册的默认值，重载失败会保留上一次完整数据。

```java
// Register once. Stream ownership stays with the caller. 调用方负责关闭流。
try (var json = resources.open(ResourceLocation.parse("example:defaults/burst.json"))) {
    PrismApi.register(json, (model, path) -> model.equals("fighter") && definition.hasPath(path));
}
```

| Trigger / 触发 | Tracks / 轨道 | Input / 入参 |
| --- | --- | --- |
| `confirmed_hit` | ring, spark, chip, point_light, impact | hit position + normal / 命中位置和法线 |
| `cast` | beam, dome | start + end / 起点和终点 |
| `reaction` | interference | center + endpoint / 中心和端点 |
| `swing` | ribbon | `PrismApi.sweep(actor, swingId, assetId, elapsedMs, root, tip)` |

## Architecture & features / 架构与特性

```mermaid
flowchart LR
    Geo[Bedrock geometry + clips] --> Solver[KineticPoseSolver]
    Frame[KineticFrame + actor history] --> Solver
    Solver --> Rig[Pose + world sockets]
    Rig --> Trails[SocketTrails + SweepHistory]
    JSON[EffectAsset + AssetLibrary] --> API[PrismApi]
    API --> Plan[FramePlan + DualClock]
    Trails --> Plan
    Plan --> Budget[FrameBudget + Capabilities]
    Budget --> Host[Safe color geometry]
    Budget --> GPU[PrismGpu + GlScope]
    GPU --> Graph[RenderGraph + TargetPool]
    Budget --> Lights[LightPool + optional Veil]
```

| Module / 模块 | What it does / 能力 |
| --- | --- |
| Prism GPU | GLSL 330/430, frame UBO, streamed off-heap meshes, instanced fragments, depth snapshots, bloom and impact passes / 分层体积、碎块实例化、深度快照、辉光与冲击帧 |
| Prism motion | Centripetal Catmull–Rom sweeps, SoA particles and collision-box fracture paths / 向心样条、分列粒子池与地形裂纹 |
| Kinetic | Clip blending, hip-to-wrist timing, two-link stance IK, foot anchors, hit recoil, flight banking and landing / 动画混合、髋至腕传力、双段腿链锁脚、受击、压弯与着陆 |

### Per-frame ceilings / 每帧上限

| Tier / 档位 | Draws | Vertices | Particles / chips | FBO | Attachments / buffers MiB | Lights | Decoration screens |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| T0 Mobile / 移动 | 10 | 16,384 | 128 / 12 | 0 | 0 / 8 | 0 | 0.75 |
| T1 Standard / 标准 | 32 | 98,304 | 512 / 48 | 6 | 64 / 32 | 0 | 2 |
| T2 Flagship / 旗舰 | 48 | 196,608 | 1,024 / 96 | 8 | 128 / 64 | 5 | 3 |

* **T0** uses host geometry with no private framebuffer. Mobile launchers, software renderers, heaps up to 2 GiB and `quality=safe` select this path. 移动启动器、软件渲染、低内存与安全模式使用宿主几何路径，实际兼容性取决于启动器和驱动。
* **T1** uses OpenGL 3.3 with optional 4.3 vertex bindings and 4.5 direct state access. Sustained high frame costs reduce detail. 标准档按驱动能力选择路径，持续超时逐级降低细节。
* **T2** requires an opt-in bridge build, Veil installed at runtime, lights enabled, at least 4 GiB of heap and `auto` or `flagship`. Compile with `./gradlew clean test jar -PveilApi=/path/to/veil-neoforge-1.21.1-4.1.2.jar`. The default build omits the driver and tops out at T1. 默认构建不含桥实现，最高 T1。启用 T2 需单独提供 Veil API 和运行时模组，依赖不会打入本库。
* **Iris** active or unknown pack state forces SAFE. Native post-processing and lights are disabled. A mismatched main target skips submission. Iris 光影开启或状态未知时关闭原生后处理与点光，无法确认主目标时跳过绘制。SAFE 是能力状态，与预算档位分开显示。

## Development & license / 开发与许可

`python tools/demo.py` regenerates the original mannequin. Headless tests cover motion, asset validation, shader expansion, pools and render planning. They do not exercise a live GPU. 使用 Python 3.10+ 可重新生成示例骨架。无头测试覆盖动作、资产、着色器展开、对象池和渲染计划，实际显示效果需在客户端验证。

PrismKinetic is licensed under [LGPL-3.0-or-later](LICENSE). Keep the license and notices when redistributing the library, provide the corresponding library source including modifications, and allow replacement of the library. Minecraft, NeoForge, Gradle and optional integrations retain their respective licenses.

本库使用 [LGPL-3.0 或后续版本](LICENSE)。再分发时请保留许可证与声明，提供相应库源码及修改，并允许用户替换该库。外部工具和依赖遵循各自的许可。

package com.kodu16.vsie.config;

import com.kodu16.vsie.content.controlseat.SeatMouseInput;
import com.kodu16.vsie.content.controlseat.SeatSteeringSettings;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Local pilot preferences; cache immutable snapshots instead of reading TOML values on every mouse callback. */
public final class SeatControlClientConfig {
    public static final String FILE_NAME = "aeroie-client.toml";
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.DoubleValue DISTANCE, YAW, PITCH, DEADZONE, CURVE, SMOOTHING, VELOCITY_SCALE;
    private static final ModConfigSpec.DoubleValue YAW_RATE, PITCH_RATE, ROLL_RATE, RESPONSE;
    private static final ModConfigSpec.BooleanValue VELOCITY_MODE, INVERT_YAW, INVERT_PITCH;
    private static final ModConfigSpec.IntValue SEND_INTERVAL;
    private record Snapshot(SeatMouseInput.Settings mouse, SeatSteeringSettings steering, int sendInterval) { }
    private static volatile Snapshot snapshot = new Snapshot(SeatMouseInput.Settings.DEFAULT, SeatSteeringSettings.DEFAULT, 25);

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("Control-seat mouse settings. Changes reload automatically; restart control after changing input mode.",
                "控制椅鼠标设置：支持文件热重载；切换输入模式后建议重新锁定视角。带速率的配置会同步给服务端并再次限制范围。")
                .push("seatMouse");
        DISTANCE = builder.comment("Mouse-coordinate distance from center to full input on either axis. 两轴满输入位移。")
                .defineInRange("fullScaleDistance", 400.0, 100.0, 2000.0);
        YAW = builder.comment("Yaw sensitivity multiplier. 水平灵敏度，越大越灵敏。")
                .defineInRange("yawSensitivity", 1.0, 0.1, 4.0);
        PITCH = builder.comment("Pitch sensitivity multiplier. 垂直灵敏度，默认与水平一致。")
                .defineInRange("pitchSensitivity", 1.0, 0.1, 4.0);
        DEADZONE = builder.comment("Fraction of full input ignored around center. 中心死区比例，默认约两单位鼠标位移。")
                .defineInRange("deadzone", 0.005, 0.0, 0.15);
        CURVE = builder.comment("1 is linear; larger values soften the center. 曲线指数，1为线性，增大可降低中心灵敏度。")
                .defineInRange("curveExponent", 1.15, 1.0, 3.0);
        SMOOTHING = builder.comment("Mouse smoothing time constant in milliseconds; 0 disables it. 鼠标平滑时间常数（毫秒），0关闭。")
                .defineInRange("smoothingMillis", 25.0, 0.0, 150.0);
        VELOCITY_MODE = builder.comment("False: virtual stick retains displacement; true: input follows mouse movement speed. false为位置摇杆，true为增量模式。")
                .define("velocityMode", false);
        VELOCITY_SCALE = builder.comment("Mouse-coordinate units per second for full input in velocity mode. 增量模式满输入移动速度。")
                .defineInRange("velocityFullScale", 600.0, 100.0, 3000.0);
        INVERT_YAW = builder.comment("Invert horizontal mouse input. 反转水平输入。")
                .define("invertYaw", false);
        INVERT_PITCH = builder.comment("Invert vertical mouse input. 反转垂直输入。")
                .define("invertPitch", false);
        SEND_INTERVAL = builder.comment("Minimum input packet interval in milliseconds, sampled on render frames without a new thread. 输入包最短间隔（毫秒）。")
                .defineInRange("sendIntervalMillis", 25, 16, 100);
        builder.pop().comment("Assisted turn-rate targets; physical thruster authority still limits actual acceleration.",
                "力矩辅助开启时跟踪目标转速；关闭后松手保留惯性。实际响应仍受推进器能力限制。")
                .push("seatSteering");
        YAW_RATE = builder.comment("Maximum yaw rate in degrees per second. 最大偏航角速度（度/秒）。")
                .defineInRange("maxYawDegreesPerSecond", 75.0, 15.0, 180.0);
        PITCH_RATE = builder.comment("Maximum pitch rate in degrees per second. 最大俯仰角速度（度/秒）。")
                .defineInRange("maxPitchDegreesPerSecond", 75.0, 15.0, 180.0);
        ROLL_RATE = builder.comment("Maximum keyboard roll rate in degrees per second. 最大滚转角速度（度/秒）。")
                .defineInRange("maxRollDegreesPerSecond", 90.0, 15.0, 240.0);
        RESPONSE = builder.comment("Rate response per second; larger values turn and stop faster. 转速响应，越大转向及回中刹停越快。")
                .defineInRange("rateResponse", 8.0, 2.0, 20.0);
        builder.pop();
        SPEC = builder.build();
    }

    private SeatControlClientConfig() { }

    public static void register(ModContainer container, IEventBus modBus) {
        container.registerConfig(ModConfig.Type.CLIENT, SPEC, FILE_NAME);
        modBus.addListener((ModConfigEvent.Loading event) -> refresh(event));
        modBus.addListener((ModConfigEvent.Reloading event) -> refresh(event));
    }

    private static void refresh(ModConfigEvent event) {
        if (event.getConfig().getSpec() != SPEC) return;
        snapshot = new Snapshot(new SeatMouseInput.Settings(DISTANCE.get(), YAW.get(), PITCH.get(), DEADZONE.get(),
                CURVE.get(), SMOOTHING.get() / 1000, VELOCITY_MODE.get(), VELOCITY_SCALE.get(), INVERT_YAW.get(), INVERT_PITCH.get()),
                new SeatSteeringSettings(YAW_RATE.get().floatValue(), PITCH_RATE.get().floatValue(),
                        ROLL_RATE.get().floatValue(), RESPONSE.get().floatValue()), SEND_INTERVAL.get());
    }

    public static SeatMouseInput.Settings mouseSettings() { return snapshot.mouse(); }
    public static SeatSteeringSettings steeringSettings() { return snapshot.steering(); }
    public static int sendIntervalMillis() { return snapshot.sendInterval(); }
}

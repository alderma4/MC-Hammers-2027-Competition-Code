package frc.robot.subsystems;

import com.ctre.phoenix6.StatusCode;
import com.ctre.phoenix6.controls.SolidColor;
import com.ctre.phoenix6.hardware.CANdle;
import com.ctre.phoenix6.signals.RGBWColor;
import edu.wpi.first.wpilibj2.command.SubsystemBase;

/** Sets the CANdle and attached strip to a solid color. */
public class LEDSubsystem extends SubsystemBase {
    private static final int ONBOARD_LED_COUNT = 8;

    private final CANdle candle;
    private final SolidColor solidColor;

    public LEDSubsystem(int deviceId, int stripLedCount) {
        candle = new CANdle(deviceId);
        solidColor = new SolidColor(0, ONBOARD_LED_COUNT + stripLedCount - 1);
    }

    public StatusCode setColor(RGBWColor color) {
        return candle.setControl(solidColor.withColor(color));
    }
}

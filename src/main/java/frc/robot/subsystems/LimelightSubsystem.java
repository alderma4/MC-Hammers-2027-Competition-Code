package frc.robot.subsystems;

import java.util.Optional;

import edu.wpi.first.math.geometry.Pose2d;
import edu.wpi.first.math.geometry.Rotation2d;
import edu.wpi.first.networktables.DoubleArraySubscriber;
import edu.wpi.first.networktables.NetworkTable;
import edu.wpi.first.networktables.NetworkTableInstance;
import edu.wpi.first.networktables.StructPublisher;
import edu.wpi.first.wpilibj.RobotController;
import edu.wpi.first.wpilibj2.command.SubsystemBase;

/** Reads MegaTag2 observations and publishes camera diagnostics. */
public class LimelightSubsystem extends SubsystemBase {
    private static final double MAX_MEASUREMENT_AGE_SECONDS = 0.25;

    private final NetworkTable limelightTable = NetworkTableInstance.getDefault().getTable("limelight");
    private final NetworkTable visionTable = NetworkTableInstance.getDefault().getTable("Vision");
    private final DoubleArraySubscriber mt2Subscriber =
        limelightTable.getDoubleArrayTopic("botpose_orb_wpiblue").subscribe(new double[0]);
    private final StructPublisher<Pose2d> visionPosePublisher =
        visionTable.getStructTopic("MegaTag2Pose", Pose2d.struct).publish();

    private long lastProcessedTimestamp;
    private boolean previousInitializePoseRequest;

    public LimelightSubsystem() {
        limelightTable.getEntry("initialize_pose").setDefaultBoolean(false);
    }

    record Observation(Pose2d pose, double timestampSeconds, boolean isNew, boolean hasValidCaptureTime) {}

    /** Called once per drivetrain cycle with the estimated field heading. */
    Optional<Observation> readMegaTag2(Rotation2d fieldHeading) {
        limelightTable.getEntry("robot_orientation_set")
            .setDoubleArray(new double[] {fieldHeading.getDegrees(), 0, 0, 0, 0, 0});

        // Read the pose and its NetworkTables timestamp from the same update.
        var update = mt2Subscriber.getAtomic();
        double[] values = update.value;
        long timestamp = update.timestamp;
        boolean isNew = timestamp > lastProcessedTimestamp;
        if (isNew) {
            lastProcessedTimestamp = timestamp;
        }

        double updateAgeSeconds = timestamp > 0
            ? (RobotController.getFPGATime() - timestamp) / 1_000_000.0
            : Double.POSITIVE_INFINITY;
        boolean fresh = updateAgeSeconds >= 0.0 && updateAgeSeconds < MAX_MEASUREMENT_AGE_SECONDS;
        boolean hasTag = values.length >= 8 && values[7] > 0;
        boolean validPose = hasTag && fresh
            && Double.isFinite(values[0]) && Double.isFinite(values[1])
            && Double.isFinite(values[5]) && Double.isFinite(values[6]);

        visionTable.getEntry("MegaTag2AgeSeconds").setDouble(updateAgeSeconds);
        visionTable.getEntry("MegaTag2HasTag").setBoolean(hasTag);
        visionTable.getEntry("MegaTag2Valid").setBoolean(validPose);
        visionTable.getEntry("MegaTag2NewUpdate").setBoolean(isNew);
        if (!validPose) {
            return Optional.empty();
        }

        Pose2d pose = new Pose2d(values[0], values[1], Rotation2d.fromDegrees(values[5]));
        if (isNew) {
            visionPosePublisher.set(pose);
        }

        // Subtract camera latency and leave the result in FPGA time for the drivetrain.
        double latencySeconds = values[6] / 1_000.0;
        double captureTimestampSeconds = timestamp / 1_000_000.0 - latencySeconds;
        double captureAgeSeconds = RobotController.getFPGATime() / 1_000_000.0 - captureTimestampSeconds;
        visionTable.getEntry("MegaTag2MeasurementAgeSeconds").setDouble(captureAgeSeconds);

        boolean hasValidCaptureTime = Double.isFinite(captureTimestampSeconds)
            && latencySeconds >= 0.0 && latencySeconds < MAX_MEASUREMENT_AGE_SECONDS
            && captureAgeSeconds >= 0.0 && captureAgeSeconds < MAX_MEASUREMENT_AGE_SECONDS;
        return Optional.of(new Observation(pose, captureTimestampSeconds, isNew, hasValidCaptureTime));
    }

    boolean consumeInitializePosePress() {
        boolean requested = limelightTable.getEntry("initialize_pose").getBoolean(false);
        boolean pressed = requested && !previousInitializePoseRequest;
        previousInitializePoseRequest = requested;
        return pressed;
    }
}

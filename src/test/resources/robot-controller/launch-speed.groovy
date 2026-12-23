import com.neuronrobotics.bowlerstudio.creature.WalkingSpeedLimits
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics
import com.neuronrobotics.sdk.addons.kinematics.MobileBase
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR
import com.neuronrobotics.sdk.common.DeviceManager
import com.neuronrobotics.sdk.util.ThreadUtil
import com.neuronrobotics.bowlerstudio.assets.ConfigurationDatabase
import com.neuronrobotics.bowlerstudio.scripting.ScriptingEngine
import com.neuronrobotics.sdk.addons.gamepad.BowlerJInputDevice
import com.neuronrobotics.sdk.addons.gamepad.IGameControlEvent

TransformNR attachmentPivot(MobileBase base) {
	List<DHParameterKinematics> limbs = base.getAllDHChains()
	double x = 0, y = 0, z = 0
	for (DHParameterKinematics limb : limbs) {
		TransformNR attachment = limb.getRobotToFiducialTransform()
		x += attachment.getX()
		y += attachment.getY()
		z += attachment.getZ()
	}
	// No limbs: pivot about the body-frame origin;
	if (!limbs.isEmpty()) {
		x /= limbs.size()
		y /= limbs.size()
		z /= limbs.size()
	}
	TransformNR center = base.getRobotToFiducialTransform().times(new TransformNR(x, y, z))
	// Change the pivot position without changing the configured joystick axes;
	TransformNR pivot = base.getIMUFromCentroid().copy()
	pivot.setX(center.getX())
	pivot.setY(center.getY())
	pivot.setZ(center.getZ())
	return pivot
}

boolean poseAtAttachmentCenter(MobileBase base, TransformNR origin, TransformNR pivot,
		TransformNR delta, HashMap<DHParameterKinematics, TransformNR> tips) {
	// The legacy pose API conjugates its input around pivot;
	TransformNR command = pivot.inverse().times(origin).times(pivot).times(delta)
	return base.pose(command, pivot, tips)
}

class KatapultControllerMapping implements IGameControlEvent, Runnable, AutoCloseable {
	// Match BowlerStudio JogThread's displacement window;
	private static final double DRIVE_SECONDS = 0.032
	private double walkingSpeedMetersPerSecond = 0.1
	private final MobileBase base
	private final Closure findPivot
	private final Closure applyPose
	private double forward = 0, strafe = 0, turn = 0, pitch = 0
	private boolean walkMode = true, requestedWalkMode = true
	private boolean capturePose = false, moving = false, closed = false
	private TransformNR origin = new TransformNR()
	private TransformNR pivot = new TransformNR()
	private HashMap<DHParameterKinematics, TransformNR> tips = new HashMap<>()

	KatapultControllerMapping(MobileBase base, Closure findPivot, Closure applyPose) {
		this.base = base
		this.findPivot = findPivot
		this.applyPose = applyPose
	}

	public synchronized void setWalkingSpeedMetersPerSecond(double metersPerSecond) {
		WalkingSpeedLimits.validateMetersPerSecond(metersPerSecond)
		walkingSpeedMetersPerSecond = metersPerSecond
	}

	private boolean activeInput() {
		return Math.abs(forward) > 0.001 || Math.abs(strafe) > 0.001 ||
				Math.abs(turn) > 0.001 || Math.abs(pitch) > 0.001
	}

	private void stopDrive() {
		// Older standalone SDKs do not expose drive cancellation;
		if (!base.metaClass.respondsTo(base, 'stopDrive').isEmpty())
			base.stopDrive()
	}

	@Override
	public synchronized void onEvent(String name, float value) {
		if (closed) return
		switch (name) {
			case 'r-joy-up-down': forward = -value; break
			case 'l-joy-left-right': strafe = -value; break
			case 'r-joy-left-right': turn = -value; break
			case 'l-joy-up-down': pitch = value; break
			case 'x-mode':
				if (value > 0) {
					requestedWalkMode = true
					capturePose = false
				}
				break
			case 'y-mode':
				if (value > 0) {
					requestedWalkMode = false
					capturePose = true
				}
				break
		}
		if (activeInput()) moving = true
	}

	@Override
	public synchronized void run() {
		if (closed) return
		if (walkMode && !requestedWalkMode) stopDrive()
		if (capturePose) {
			origin = base.getFiducialToGlobalTransform().copy()
			pivot = findPivot.call(base)
			tips = new HashMap<>()
			for (DHParameterKinematics leg : base.getLegs())
				tips.put(leg, leg.getCurrentTaskSpaceTransform().copy())
			capturePose = false
		}
		if (!walkMode && requestedWalkMode)
			applyPose.call(base, origin, pivot, new TransformNR(), tips)
		walkMode = requestedWalkMode
		if (!walkMode) {
			TransformNR delta = new TransformNR(0, -10 * turn, 10 * forward,
					new RotationNR(0, 10 * strafe, 5 * pitch))
			applyPose.call(base, origin, pivot, delta, tips)
		} else if (activeInput()) {
			TransformNR delta = WalkingSpeedLimits.driveDelta(base, forward, strafe, turn,
					DRIVE_SECONDS, walkingSpeedMetersPerSecond)
			if (delta.getRotation().getRotationAzimuthDegrees() != 0) {
				TransformNR center = findPivot.call(base)
				// Share the pose center position; keep driving axes independent of IMU orientation;
				TransformNR around = new TransformNR(center.getX(), center.getY(), center.getZ())
				delta = around.times(delta).times(around.inverse())
			}
			base.DriveArc(delta, DRIVE_SECONDS)
		} else if (moving) {
			stopDrive()
		}
		// Release activity only after the final neutral command;
		moving = activeInput()
	}

	public synchronized String getControllerMode() {
		return walkMode ? 'drive' : 'pose'
	}

	public String getDriveModeButton() {
		return 'X'
	}

	public String getPoseModeButton() {
		return 'Y'
	}

	public synchronized boolean isMoving() {
		return moving
	}

	public synchronized void reset() {
		if (closed) return
		forward = strafe = turn = pitch = 0
		walkMode = requestedWalkMode = true
		capturePose = moving = false
		origin = new TransformNR()
		pivot = new TransformNR()
		tips.clear()
		stopDrive()
	}

	@Override
	public synchronized void close() {
		if (closed) return
		try {
			// Discarded, unused mappings must not stop another mapping's robot;
			if (moving || !walkMode) reset()
		} finally {
			closed = true
		}
	}
}

public KatapultControllerMapping createControllerMapping(MobileBase base) {
	return new KatapultControllerMapping(base,
			{ MobileBase robot -> attachmentPivot(robot) },
			{ MobileBase robot, TransformNR origin, TransformNR pivot, TransformNR delta,
				HashMap<DHParameterKinematics, TransformNR> tips ->
				poseAtAttachmentCenter(robot, origin, pivot, delta, tips) })
}

//ScriptingEngine.pull("https://github.com/CommonWealthRobotics/DeviceProviders.git");
//ScriptingEngine.gitScriptRun("https://github.com/CommonWealthRobotics/DeviceProviders.git",
//		"loadAll.groovy", null);

String robotName = ConfigurationDatabase.getObject("katapult", "robotName", "Luna")
String robotGit = ConfigurationDatabase.getObject("katapult", "robotGit", "https://github.com/OperationSmallKat/Luna.git")
String robotGitFile = ConfigurationDatabase.getObject("katapult", "robotGitFile", "MediumKat.xml")
String linkDeviceName = ConfigurationDatabase.getObject("katapult", "linkDeviceName", "midnight")
def gameControllerNames = ConfigurationDatabase.getObject("katapult", "gameControllerNames", [
	"Dragon",
	"X-Box",
	"Game",
	"XBOX",
	"Microsoft",
	"GPD"
])
println "Loading robot "+robotName+" "+robotGit+" "+robotGitFile+" "+linkDeviceName
MobileBase cat =DeviceManager.getSpecificDevice(robotName, {
	return ScriptingEngine.gitScriptRun(	robotGit,
			robotGitFile,null);
})
def device = DeviceManager.getSpecificDevice(linkDeviceName)
try{
	if(device.simple.isVirtual()) {
		println "SmallKat Device is virtual"
		//return;
	}
}catch(Throwable t){
	// not all devices have this class structure and will except on this test
}
BowlerJInputDevice g
List<String> alreadyConnected = DeviceManager.listConnectedDevice(BowlerJInputDevice.class)
if(alreadyConnected.size()==0) {
	try {
		//Check if the device already exists in the device Manager
		g=DeviceManager.getSpecificDevice("gamepad",{
			def t = new BowlerJInputDevice(gameControllerNames); //
			t.connect(); // Connect to it.
			return t
		})
	}catch(Throwable t) {
		println "No game controllers found, Searched:\n"+gameControllerNames
		return;
	}
}else {
	def name =alreadyConnected.get(0)
	g=DeviceManager.getSpecificDevice(name)
	if(!gameControllerNames.contains(name)) {
		def newList=[]
		newList.addAll(gameControllerNames)
		newList.add(name)
		ConfigurationDatabase.setObject("katapult", "gameControllerNames", newList)
		ConfigurationDatabase.save();
	}
}



def mapping = createControllerMapping(cat)
g.addListeners(mapping)
try {
	while (!Thread.interrupted() && cat.isAvailable()) {
		ThreadUtil.wait(30)
		mapping.run()
	}
} catch (Throwable t) {
	t.printStackTrace()
} finally {
	try {
		g.removeListeners(mapping)
	} finally {
		mapping.close()
	}
}

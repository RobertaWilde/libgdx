
package com.badlogic.gdx.session;

/** Why a dungeon session stopped receiving normal progress updates. */
public enum InterruptionCause {
	/** The connection was lost, but the application process may still be alive. */
	NETWORK_DISCONNECT,
	/** The application moved to the background and may be paused by the platform. */
	APP_BACKGROUNDED,
	/** The previous process is gone. Recovery must rely only on durable state. */
	PROCESS_KILLED
}

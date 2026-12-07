/*******************************************************************************
 * Copyright 2011 See AUTHORS file.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 ******************************************************************************/

package com.badlogic.gdx.graphics.g2d;

/**
 * Immutable descriptor of a point on an {@link Animation}'s time line at which an
 * {@link AnimationEventListener} should be notified, for example the moment a footstep sound has to play.
 * <p>
 * An event is sampled per frame: it is attached to a key frame (plus an optional normalized sub-frame offset in
 * {@code [0, 1)}) and converted to a scheduled state time of {@code frameDuration * (frame + subFrameOffset)}. The
 * {@link AnimationEventTracker} fires the event on the first frame advance whose sampled state time reaches or passes
 * that scheduled time.
 * @param <T> the key frame type of the owning animation, also the type of the optional {@link #getPayload() payload}. */
public class AnimationEvent<T> {

	private final Animation<T> animation;
	private final int frame;
	private final float subFrameOffset;
	private final T payload;

	/** Creates an event scheduled at the beginning of the given key frame.
	 * @param animation the owning animation.
	 * @param frame zero based key frame index. Must be smaller than the number of key frames, so an event can be placed
	 *           exactly on the last frame but never beyond the animation duration.
	 * @param payload optional user data handed to the listener, may be {@code null}. */
	public AnimationEvent (Animation<T> animation, int frame, T payload) {
		this(animation, frame, 0f, payload);
	}

	/** Creates an event scheduled inside the given key frame.
	 * @param subFrameOffset normalized position inside the frame in {@code [0, 1)}. A value of 0.5 places the event half
	 *           a frame duration after the frame start. */
	public AnimationEvent (Animation<T> animation, int frame, float subFrameOffset, T payload) {
		if (animation == null) throw new IllegalArgumentException("animation cannot be null.");
		int frameCount = animation.getKeyFrames().length;
		if (frame < 0 || frame >= frameCount) {
			throw new IllegalArgumentException("frame must be in [0, " + (frameCount - 1) + "], got " + frame + ".");
		}
		if (subFrameOffset < 0f || subFrameOffset >= 1f) {
			throw new IllegalArgumentException("subFrameOffset must be in [0, 1), got " + subFrameOffset + ".");
		}
		this.animation = animation;
		this.frame = frame;
		this.subFrameOffset = subFrameOffset;
		this.payload = payload;
	}

	/** Creates an event scheduled at an absolute animation time. The time is converted to a frame and a sub-frame
	 * offset; times at or past the animation duration clamp to the last frame. */
	public static <T> AnimationEvent<T> atTime (Animation<T> animation, float time, T payload) {
		if (time < 0f) throw new IllegalArgumentException("time must not be negative, got " + time + ".");
		float frameDuration = animation.getFrameDuration();
		float position = time / frameDuration;
		int lastFrame = animation.getKeyFrames().length - 1;
		int frame = Math.min((int)position, lastFrame);
		float subFrameOffset = frame == lastFrame ? 0f : position - frame;
		return new AnimationEvent<T>(animation, frame, subFrameOffset, payload);
	}

	/** @return the scheduled state time of this event for the owning animation's current frame duration. */
	public float getLocalTime () {
		return animation.getFrameDuration() * (frame + subFrameOffset);
	}

	public Animation<T> getAnimation () {
		return animation;
	}

	/** @return the zero based key frame this event is attached to. */
	public int getFrame () {
		return frame;
	}

	public float getSubFrameOffset () {
		return subFrameOffset;
	}

	public T getPayload () {
		return payload;
	}

	public String toString () {
		return "AnimationEvent[frame=" + frame + ", offset=" + subFrameOffset + ", time=" + getLocalTime() + "]";
	}
}

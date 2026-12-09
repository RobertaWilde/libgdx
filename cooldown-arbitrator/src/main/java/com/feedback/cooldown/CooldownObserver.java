package com.feedback.cooldown;

/** Sink for rejection, sanitization and repair events. */
public interface CooldownObserver {
    CooldownObserver NO_OP = new CooldownObserver() {
        @Override
        public void onCooldownEvent(CooldownEvent event) {
            // No observation.
        }
    };

    void onCooldownEvent(CooldownEvent event);
}

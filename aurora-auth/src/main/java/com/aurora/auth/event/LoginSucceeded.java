package com.aurora.auth.event;

import java.time.Instant;

/** Keep credentials, access tokens and provider profiles out of the event. */
public record LoginSucceeded(long authId, String provider, Instant time, String address) {}

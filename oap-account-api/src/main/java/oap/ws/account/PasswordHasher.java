/*
 * Copyright (c) Xenoss
 * Unauthorized copying of this file, via any medium is strictly prohibited
 * Proprietary and confidential
 */

package oap.ws.account;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Password hashing used by the user storage ({@link User#password} holds the result of {@link #hash(String)}).
 */
public interface PasswordHasher {
    /**
     * @return a new salted hash of the password
     */
    @Nonnull
    String hash( @Nonnull String password );

    /**
     * @param hash stored hash, may be {@code null} (user without a password)
     * @return the password matches the stored hash
     */
    boolean matches( @Nonnull String password, @Nullable String hash );

    /**
     * Checked after a successful {@link #matches(String, String)}: {@code true} if the stored hash has to be replaced
     * with {@link #hash(String)} (legacy algorithm or outdated parameters).
     */
    default boolean needsRehash( @Nullable String hash ) {
        return false;
    }
}

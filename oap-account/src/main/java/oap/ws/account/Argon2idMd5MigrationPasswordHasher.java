/*
 * Copyright (c) Xenoss
 * Unauthorized copying of this file, via any medium is strictly prohibited
 * Proprietary and confidential
 */

package oap.ws.account;

import lombok.extern.slf4j.Slf4j;
import oap.util.Hash;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.security.MessageDigest;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * {@link Argon2idPasswordHasher} that also accepts legacy unsalted MD5 hashes ({@code Hash.md5(password)}, used before
 * Argon2id). New hashes are Argon2id; {@link #needsRehash(String)} is {@code true} for MD5, so the user storage
 * replaces an MD5 hash with Argon2id after a successful login.
 */
@Slf4j
public class Argon2idMd5MigrationPasswordHasher extends Argon2idPasswordHasher {
    public Argon2idMd5MigrationPasswordHasher() {
    }

    public Argon2idMd5MigrationPasswordHasher( int memory, int iterations, int parallelism ) {
        super( memory, iterations, parallelism );
    }

    private static boolean isLegacy( @Nullable String hash ) {
        return hash != null && !hash.startsWith( PREFIX );
    }

    @Override
    public boolean matches( @Nonnull String password, @Nullable String hash ) {
        if( isLegacy( hash ) ) {
            log.debug( "legacy md5 hash" );
            return MessageDigest.isEqual( hash.getBytes( UTF_8 ), Hash.md5( password ).getBytes( UTF_8 ) );
        }

        return super.matches( password, hash );
    }
}

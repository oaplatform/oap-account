/*
 * Copyright (c) Xenoss
 * Unauthorized copying of this file, via any medium is strictly prohibited
 * Proprietary and confidential
 */

package oap.ws.account;

import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Argon2id password hashing. The hash is stored in the PHC string format
 * {@code $argon2id$v=19$m=<memory KiB>,t=<iterations>,p=<parallelism>$<salt>$<hash>} (base64 without padding),
 * so a hash keeps the parameters it was created with: changing them does not break existing passwords,
 * {@link #needsRehash(String)} reports hashes with outdated parameters.
 * <p>
 * Hashes of other algorithms (e.g. legacy MD5) never match, see {@link Argon2idMd5MigrationPasswordHasher}.
 */
@Slf4j
public class Argon2idPasswordHasher implements PasswordHasher {
    public static final String PREFIX = "$argon2id$";
    public static final int DEFAULT_MEMORY = 19456;
    public static final int DEFAULT_ITERATIONS = 2;
    public static final int DEFAULT_PARALLELISM = 1;

    private static final int VERSION = Argon2Parameters.ARGON2_VERSION_13;
    private static final int SALT_LENGTH = 16;
    private static final int HASH_LENGTH = 32;
    private static final Base64.Encoder ENCODER = Base64.getEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getDecoder();

    public final int memory;
    public final int iterations;
    public final int parallelism;

    private final SecureRandom random = new SecureRandom();

    /**
     * OWASP minimum: 19 MiB, 2 iterations, parallelism 1.
     */
    public Argon2idPasswordHasher() {
        this( DEFAULT_MEMORY, DEFAULT_ITERATIONS, DEFAULT_PARALLELISM );
    }

    /**
     * @param memory      memory cost, KiB
     * @param iterations  time cost
     * @param parallelism number of lanes
     */
    public Argon2idPasswordHasher( int memory, int iterations, int parallelism ) {
        if( parallelism < 1 ) throw new IllegalArgumentException( "parallelism < 1" );
        if( iterations < 1 ) throw new IllegalArgumentException( "iterations < 1" );
        if( memory < 8 * parallelism ) throw new IllegalArgumentException( "memory < 8 * parallelism" );

        this.memory = memory;
        this.iterations = iterations;
        this.parallelism = parallelism;
    }

    private static byte[] generate( String password, byte[] salt, int memory, int iterations, int parallelism, int length ) {
        Argon2Parameters parameters = new Argon2Parameters.Builder( Argon2Parameters.ARGON2_id )
            .withVersion( VERSION )
            .withMemoryAsKB( memory )
            .withIterations( iterations )
            .withParallelism( parallelism )
            .withSalt( salt )
            .build();

        Argon2BytesGenerator generator = new Argon2BytesGenerator();
        generator.init( parameters );

        byte[] result = new byte[length];
        generator.generateBytes( password.getBytes( UTF_8 ), result );
        return result;
    }

    @Nullable
    private static Phc parse( @Nullable String hash ) {
        if( hash == null || !hash.startsWith( PREFIX ) ) return null;

        try {
            // "", "argon2id", "v=19", "m=..,t=..,p=..", salt, hash
            String[] parts = hash.split( "\\$" );
            if( parts.length != 6 || !( "v=" + VERSION ).equals( parts[2] ) ) return null;

            int memory = -1;
            int iterations = -1;
            int parallelism = -1;
            for( String parameter : parts[3].split( "," ) ) {
                int value = Integer.parseInt( parameter.substring( 2 ) );
                switch( parameter.substring( 0, 2 ) ) {
                    case "m=" -> memory = value;
                    case "t=" -> iterations = value;
                    case "p=" -> parallelism = value;
                    default -> {
                        return null;
                    }
                }
            }
            if( memory < 1 || iterations < 1 || parallelism < 1 ) return null;

            byte[] salt = DECODER.decode( parts[4] );
            byte[] digest = DECODER.decode( parts[5] );
            if( salt.length == 0 || digest.length == 0 ) return null;

            return new Phc( memory, iterations, parallelism, salt, digest );
        } catch( IllegalArgumentException | IndexOutOfBoundsException e ) {
            log.trace( "invalid argon2id hash", e );
            return null;
        }
    }

    @Nonnull
    @Override
    public String hash( @Nonnull String password ) {
        byte[] salt = new byte[SALT_LENGTH];
        random.nextBytes( salt );

        byte[] digest = generate( password, salt, memory, iterations, parallelism, HASH_LENGTH );

        return PREFIX + "v=" + VERSION + "$m=" + memory + ",t=" + iterations + ",p=" + parallelism
            + "$" + ENCODER.encodeToString( salt ) + "$" + ENCODER.encodeToString( digest );
    }

    @Override
    public boolean matches( @Nonnull String password, @Nullable String hash ) {
        Phc phc = parse( hash );
        if( phc == null ) {
            log.debug( "not an argon2id hash" );
            return false;
        }

        byte[] digest = generate( password, phc.salt, phc.memory, phc.iterations, phc.parallelism, phc.digest.length );
        return MessageDigest.isEqual( phc.digest, digest );
    }

    @Override
    public boolean needsRehash( @Nullable String hash ) {
        Phc phc = parse( hash );

        return phc == null
            || phc.memory != memory
            || phc.iterations != iterations
            || phc.parallelism != parallelism
            || phc.salt.length != SALT_LENGTH
            || phc.digest.length != HASH_LENGTH;
    }

    /**
     * Parsed PHC string.
     */
    private static final class Phc {
        private final int memory;
        private final int iterations;
        private final int parallelism;
        private final byte[] salt;
        private final byte[] digest;

        private Phc( int memory, int iterations, int parallelism, byte[] salt, byte[] digest ) {
            this.memory = memory;
            this.iterations = iterations;
            this.parallelism = parallelism;
            this.salt = salt;
            this.digest = digest;
        }
    }
}

/*
 * Copyright (c) Xenoss
 * Unauthorized copying of this file, via any medium is strictly prohibited
 * Proprietary and confidential
 */

package oap.ws.account;

import oap.util.Hash;
import org.testng.annotations.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class Argon2idPasswordHasherTest {
    private final Argon2idPasswordHasher hasher = new Argon2idPasswordHasher( 64, 1, 1 );

    @Test
    public void hashFormat() {
        String hash = hasher.hash( "pass" );

        assertThat( hash ).matches( "\\$argon2id\\$v=19\\$m=64,t=1,p=1\\$[A-Za-z0-9+/]{22}\\$[A-Za-z0-9+/]{43}" );
        assertThat( hasher.needsRehash( hash ) ).isFalse();
    }

    @Test
    public void matches() {
        String hash = hasher.hash( "pass" );

        assertThat( hasher.matches( "pass", hash ) ).isTrue();
        assertThat( hasher.matches( "Pass", hash ) ).isFalse();
        assertThat( hasher.matches( "", hash ) ).isFalse();
        assertThat( hasher.matches( "pass", null ) ).isFalse();
    }

    @Test
    public void unicodePassword() {
        String hash = hasher.hash( "пароль" );

        assertThat( hasher.matches( "пароль", hash ) ).isTrue();
        assertThat( hasher.matches( "пароль1", hash ) ).isFalse();
    }

    @Test
    public void saltIsRandom() {
        String hash1 = hasher.hash( "pass" );
        String hash2 = hasher.hash( "pass" );

        assertThat( hash1 ).isNotEqualTo( hash2 );
        assertThat( hasher.matches( "pass", hash1 ) ).isTrue();
        assertThat( hasher.matches( "pass", hash2 ) ).isTrue();
    }

    @Test
    public void legacyMd5DoesNotMatch() {
        assertThat( hasher.matches( "pass", Hash.md5( "pass" ) ) ).isFalse();
        assertThat( hasher.needsRehash( Hash.md5( "pass" ) ) ).isTrue();
    }

    @Test
    public void invalidHashDoesNotMatch() {
        assertThat( hasher.matches( "pass", "$argon2id$" ) ).isFalse();
        assertThat( hasher.matches( "pass", "$argon2id$v=19$m=64,t=1,p=1$!!!$!!!" ) ).isFalse();
        assertThat( hasher.matches( "pass", "$argon2id$v=16$m=64,t=1,p=1$c2FsdHNhbHQ$aGFzaA" ) ).isFalse();
        assertThat( hasher.matches( "pass", "$argon2id$v=19$m=64,x=1,p=1$c2FsdHNhbHQ$aGFzaA" ) ).isFalse();
        assertThat( hasher.needsRehash( "$argon2id$" ) ).isTrue();
    }

    @Test
    public void parametersAreTakenFromHash() {
        String hash = hasher.hash( "pass" );
        Argon2idPasswordHasher stronger = new Argon2idPasswordHasher( 128, 2, 2 );

        assertThat( stronger.matches( "pass", hash ) ).isTrue();
        assertThat( stronger.needsRehash( hash ) ).isTrue();
        assertThat( stronger.hash( "pass" ) ).startsWith( "$argon2id$v=19$m=128,t=2,p=2$" );
    }

    @Test
    public void invalidParameters() {
        assertThatThrownBy( () -> new Argon2idPasswordHasher( 64, 0, 1 ) ).isInstanceOf( IllegalArgumentException.class );
        assertThatThrownBy( () -> new Argon2idPasswordHasher( 64, 1, 0 ) ).isInstanceOf( IllegalArgumentException.class );
        assertThatThrownBy( () -> new Argon2idPasswordHasher( 8, 1, 2 ) ).isInstanceOf( IllegalArgumentException.class );
    }

    @Test
    public void md5Migration() {
        Argon2idMd5MigrationPasswordHasher migration = new Argon2idMd5MigrationPasswordHasher( 64, 1, 1 );
        String md5 = Hash.md5( "pass" );

        assertThat( migration.matches( "pass", md5 ) ).isTrue();
        assertThat( migration.matches( "wrong", md5 ) ).isFalse();
        assertThat( migration.matches( "pass", null ) ).isFalse();
        assertThat( migration.needsRehash( md5 ) ).isTrue();

        String hash = migration.hash( "pass" );
        assertThat( hash ).startsWith( Argon2idPasswordHasher.PREFIX );
        assertThat( migration.matches( "pass", hash ) ).isTrue();
        assertThat( migration.matches( "wrong", hash ) ).isFalse();
        assertThat( migration.needsRehash( hash ) ).isFalse();
    }
}

package oap.ws.sso;

import oap.util.Hash;
import oap.ws.account.Argon2idPasswordHasher;
import org.testng.annotations.Test;

import static oap.http.Http.StatusCode.UNAUTHORIZED;
import static oap.http.test.HttpAsserts.assertPost;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code password-hasher-argon2id-md5-migration}: a legacy MD5 hash matches and is rehashed to Argon2id on login.
 */
public class PasswordHasherMd5MigrationWSTest extends PasswordHasherWSTest {
    public PasswordHasherMd5MigrationWSTest() {
        super( true );
    }

    @Test
    @Override
    public void legacyMd5() {
        addMd5User( "md5@test.com", "pass" );

        assertPost( accountFixture.httpUrl( "/auth/login" ), login( "md5@test.com", "wrong" ) ).hasCode( UNAUTHORIZED );
        assertThat( storedPassword( "md5@test.com" ) ).isEqualTo( Hash.md5( "pass" ) );

        accountFixture.assertLogin( "md5@test.com", "pass" );
        String rehashed = storedPassword( "md5@test.com" );
        assertThat( rehashed ).startsWith( Argon2idPasswordHasher.PREFIX );

        accountFixture.assertLogin( "md5@test.com", "pass" );
        assertThat( storedPassword( "md5@test.com" ) ).isEqualTo( rehashed );
        assertPost( accountFixture.httpUrl( "/auth/login" ), login( "md5@test.com", "wrong" ) ).hasCode( UNAUTHORIZED );
    }
}

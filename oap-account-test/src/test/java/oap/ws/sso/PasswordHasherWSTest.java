package oap.ws.sso;

import oap.storage.Storage;
import oap.storage.mongo.MongoFixture;
import oap.testng.Fixtures;
import oap.testng.SystemTimerFixture;
import oap.testng.TestDirectoryFixture;
import oap.util.Hash;
import oap.ws.account.Argon2idPasswordHasher;
import oap.ws.account.User;
import oap.ws.account.UserData;
import oap.ws.account.testing.AccountFixture;
import org.testng.annotations.Test;

import java.util.HashMap;
import java.util.Map;

import static oap.http.Http.StatusCode.UNAUTHORIZED;
import static oap.http.test.HttpAsserts.assertPost;
import static oap.ws.account.Roles.USER;
import static oap.ws.account.testing.AbstractAccountFixture.DEFAULT_ORGANIZATION_ID;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Default password hasher: Argon2id only, a legacy MD5 hash does not match.
 */
public class PasswordHasherWSTest extends Fixtures {
    protected final AccountFixture accountFixture;

    public PasswordHasherWSTest() {
        this( false );
    }

    protected PasswordHasherWSTest( boolean md5Migration ) {
        fixture( new SystemTimerFixture() );
        TestDirectoryFixture testDirectoryFixture = fixture( new TestDirectoryFixture() );
        MongoFixture mongoFixture = fixture( new MongoFixture( "MONGO" ) );
        AccountFixture fixture = new AccountFixture( testDirectoryFixture, mongoFixture );
        if( md5Migration ) {
            fixture.withConfResource( PasswordHasherWSTest.class, "/application-account.fixture-md5-migration.conf" );
        }
        accountFixture = fixture( fixture );
    }

    protected static String login( String email, String password ) {
        return "{\"email\": \"" + email + "\", \"password\": \"" + password + "\"}";
    }

    protected void addMd5User( String email, String password ) {
        accountFixture.userStorage().store(
            new UserData( new User( null, email, "fn", "ln", Hash.md5( password ), true ), new HashMap<>( Map.of( DEFAULT_ORGANIZATION_ID, USER ) ) ),
            Storage.MODIFIED_BY_SYSTEM );
    }

    protected String storedPassword( String email ) {
        return accountFixture.userStorage().get( email ).orElseThrow().user.password;
    }

    @Test
    public void argon2id() {
        accountFixture.addUser( "argon2@test.com", "pass", Map.of( DEFAULT_ORGANIZATION_ID, USER ) );

        assertThat( storedPassword( "argon2@test.com" ) ).startsWith( Argon2idPasswordHasher.PREFIX );
        accountFixture.assertLogin( "argon2@test.com", "pass" );
        assertPost( accountFixture.httpUrl( "/auth/login" ), login( "argon2@test.com", "wrong" ) ).hasCode( UNAUTHORIZED );
    }

    @Test
    public void legacyMd5() {
        addMd5User( "md5@test.com", "pass" );

        assertPost( accountFixture.httpUrl( "/auth/login" ), login( "md5@test.com", "pass" ) ).hasCode( UNAUTHORIZED );
        assertThat( storedPassword( "md5@test.com" ) ).isEqualTo( Hash.md5( "pass" ) );
    }
}

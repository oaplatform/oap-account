package oap.ws.account;

import oap.storage.Storage;
import oap.util.Hash;
import org.testng.annotations.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class UserStorageTest {
    private static final Argon2idPasswordHasher HASHER = new Argon2idPasswordHasher( 64, 1, 1 );

    @Test
    public void testGetInfo() {
        UserStorage userStorage = new UserStorage( 100, new GodMode(), HASHER );
        userStorage.store( new UserData( new User( null, "test@email", "fn", "ln" ) ), Storage.MODIFIED_BY_SYSTEM );

        assertThat( userStorage.getInfo( "test@email", "unknown" ) )
            .containsExactly(
                new UserService.UserInfo( "TSTML", "test@email", "fn", "ln" ),
                new UserService.UserInfo( "unknown", "unknown", null, null ) );
    }

    @Test
    public void godEmailIsReserved() {
        GodMode godMode = new GodMode();
        godMode.setEnabled( false );
        UserStorage userStorage = new UserStorage( 100, godMode, HASHER );

        assertThatThrownBy( () -> userStorage.createUser( new User( null, "GOD@localhost", "fn", "ln", "pass", true ), Map.of( "DFLT", "USER" ), Storage.MODIFIED_BY_SYSTEM ) )
            .isInstanceOf( IllegalArgumentException.class )
            .hasMessageContaining( "reserved" );
        assertThatThrownBy( () -> userStorage.store( new UserData( new User( null, GodMode.DEFAULT_EMAIL ) ), Storage.MODIFIED_BY_SYSTEM ) )
            .isInstanceOf( IllegalArgumentException.class );
        assertThatThrownBy( () -> userStorage.store( new UserData( new User( GodMode.GOD_ID, "other@localhost" ) ), Storage.MODIFIED_BY_SYSTEM ) )
            .isInstanceOf( IllegalArgumentException.class );

        assertThat( userStorage.list() ).isEmpty();
    }

    @Test
    public void createUserHashesPassword() {
        UserStorage userStorage = new UserStorage( 100, new GodMode(), HASHER );
        userStorage.createUser( new User( null, "test@email", "fn", "ln", "pass", true ), Map.of( "DFLT", "USER" ), Storage.MODIFIED_BY_SYSTEM );

        assertThat( userStorage.get( "test@email" ).orElseThrow().user.password ).startsWith( Argon2idPasswordHasher.PREFIX );
        assertThat( userStorage.authenticate( "test@email", "pass" ) ).isPresent();
        assertThat( userStorage.authenticate( "test@email", "wrong" ) ).isEmpty();
        assertThat( userStorage.authenticate( "unknown@email", "pass" ) ).isEmpty();

        userStorage.passwd( "test@email", "pass2", Storage.MODIFIED_BY_SYSTEM );
        assertThat( userStorage.authenticate( "test@email", "pass" ) ).isEmpty();
        assertThat( userStorage.authenticate( "test@email", "pass2" ) ).isPresent();
    }

    @Test
    public void legacyMd5IsRejectedByDefault() {
        UserStorage userStorage = new UserStorage( 100, new GodMode(), HASHER );
        userStorage.store( new UserData( new User( null, "test@email", "fn", "ln", Hash.md5( "pass" ), true ) ), Storage.MODIFIED_BY_SYSTEM );

        assertThat( userStorage.authenticate( "test@email", "pass" ) ).isEmpty();
        assertThat( userStorage.get( "test@email" ).orElseThrow().user.password ).isEqualTo( Hash.md5( "pass" ) );
    }

    @Test
    public void legacyMd5IsRehashedOnLogin() {
        UserStorage userStorage = new UserStorage( 100, new GodMode(), new Argon2idMd5MigrationPasswordHasher( 64, 1, 1 ) );
        userStorage.store( new UserData( new User( null, "test@email", "fn", "ln", Hash.md5( "pass" ), true ) ), Storage.MODIFIED_BY_SYSTEM );

        assertThat( userStorage.authenticate( "test@email", "wrong" ) ).isEmpty();
        assertThat( userStorage.get( "test@email" ).orElseThrow().user.password ).isEqualTo( Hash.md5( "pass" ) );

        assertThat( userStorage.authenticate( "test@email", "pass" ) ).isPresent();
        String rehashed = userStorage.get( "test@email" ).orElseThrow().user.password;
        assertThat( rehashed ).startsWith( Argon2idPasswordHasher.PREFIX );

        assertThat( userStorage.authenticate( "test@email", "pass" ) ).isPresent();
        assertThat( userStorage.get( "test@email" ).orElseThrow().user.password ).isEqualTo( rehashed );
    }

    @Test
    public void unconfirmedOrBannedUserIsNotAuthenticated() {
        UserStorage userStorage = new UserStorage( 100, new GodMode(), HASHER );
        userStorage.createUser( new User( null, "test@email", "fn", "ln", "pass", false ), Map.of( "DFLT", "USER" ), Storage.MODIFIED_BY_SYSTEM );
        assertThat( userStorage.authenticate( "test@email", "pass" ) ).isEmpty();

        userStorage.confirm( "test@email", Storage.MODIFIED_BY_SYSTEM );
        assertThat( userStorage.authenticate( "test@email", "pass" ) ).isPresent();

        userStorage.ban( "test@email", true, Storage.MODIFIED_BY_SYSTEM );
        assertThat( userStorage.authenticate( "test@email", "pass" ) ).isEmpty();
    }
}

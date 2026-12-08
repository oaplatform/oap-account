/*
 * The MIT License (MIT)
 *
 * Copyright (c) Open Application Platform Authors
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package oap.ws.account.testing;

import lombok.extern.slf4j.Slf4j;
import oap.application.testng.AbstractKernelFixture;
import oap.http.test.HttpAsserts;
import oap.json.Binder;
import oap.mail.MailQueue;
import oap.mail.TransportMock;
import oap.storage.Storage;
import oap.storage.mongo.MongoFixture;
import oap.testng.TestDirectoryFixture;
import oap.ws.account.AccountMailman;
import oap.ws.account.GodMode;
import oap.ws.account.OrganizationStorage;
import oap.ws.account.User;
import oap.ws.account.UserData;
import oap.ws.account.UserStorage;
import oap.ws.account.testing.migration._0001__DefaultOrgAdminUnit;
import oap.ws.sso.UserProvider;

import java.util.Map;
import java.util.concurrent.TimeUnit;

import static oap.io.Resources.urlOrThrow;

/**
 * variables:
 * <ul>
 *     <li>mongo.* - {@link oap.storage.mongo.MongoFixture}</li>
 *     <li>SESSION_MANAGER_EXPIRATION_TIME</li>
 *     <li>GOD_MODE_ENABLED</li>
 *     <li>DEFAULT_ORGANIZATION_ID</li>
 *     <li>DEFAULT_ORGANIZATION_NAME</li>
 *     <li>DEFAULT_ORGANIZATION_DESCRIPTION</li>
 *     <li>DEFAULT_ORGANIZATION_READ_ONLY</li>
 * </ul>
 *
 * @see oap.application.testng.AbstractKernelFixture
 */
@Slf4j
public abstract class AbstractAccountFixture<Self extends AbstractAccountFixture<Self>> extends AbstractKernelFixture<Self> {
    public static final String DEFAULT_PASSWORD = "Xenoss123";
    public static final String DEFAULT_ACCOUNT_ID = "DFLTACCT";
    public static final String DEFAULT_ORGANIZATION_ID = "DFLT";
    public static final String DEFAULT_ORGANIZATION_ADMIN_EMAIL = "orgadmin@admin.com";
    public static final String SYSTEM_ORGANIZATION_ADMIN_EMAIL = "systemadmin@admin.com";
    /**
     * Test system admin, seeded by {@link _0001__DefaultOrgAdminUnit}.
     */
    public static final String DEFAULT_ADMIN_EMAIL = _0001__DefaultOrgAdminUnit.ADMIN_EMAIL;
    public static final User ORG_ADMIN_USER = new User( null, "org@admin.com", "Joe", "Haserton", DEFAULT_PASSWORD, true );
    public static final User REGULAR_USER = new User( null, "user@admin.com", "Joe", "Epstein", DEFAULT_PASSWORD, true );

    public AbstractAccountFixture( TestDirectoryFixture testDirectoryFixture, MongoFixture mongoFixture ) {
        super( testDirectoryFixture, urlOrThrow( AbstractAccountFixture.class, "/application-account.fixture.conf" ) );

        addDependency( "mongo", mongoFixture );

        define( "SESSION_MANAGER_EXPIRATION_TIME", "24h" );
    }

    /**
     * @deprecated Mongock was replaced by Flamingock: changes are discovered at compile time (flamingock-processor +
     * {@code @EnableFlamingock} with a unique stage name in the module that contains them) and every change on the
     * classpath is applied. The package is ignored.
     */
    @Deprecated
    @SuppressWarnings( "unchecked" )
    public Self withMigration( String migrationPackage ) {
        return ( Self ) this;
    }

    @SuppressWarnings( "unchecked" )
    public Self withSessionManagerExpirationTime( long value, TimeUnit timeUnit ) {
        define( "SESSION_MANAGER_EXPIRATION_TIME", timeUnit.toMillis( value ) );

        return ( Self ) this;
    }

    @SuppressWarnings( "unchecked" )
    public Self assertAdminLogin() {
        assertLogin( DEFAULT_ADMIN_EMAIL, DEFAULT_PASSWORD );

        return ( Self ) this;
    }

    @SuppressWarnings( "unchecked" )
    public Self assertSystemAdminLogin() {
        assertLogin( SYSTEM_ORGANIZATION_ADMIN_EMAIL, DEFAULT_PASSWORD );

        return ( Self ) this;
    }

    /**
     * Creates a god mode challenge in-process and logs in with it via {@code POST /auth/god-mode}.
     */
    @SuppressWarnings( "unchecked" )
    public Self assertGodModeLogin() {
        GodMode.Challenge challenge = godMode().challenge();
        SecureWSHelper.assertGodModeLogin( challenge.id(), challenge.password(), defaultHttpPort() );

        return ( Self ) this;
    }

    @SuppressWarnings( "unchecked" )
    public Self assertOrgAdminLogin() {
        assertLogin( DEFAULT_ORGANIZATION_ADMIN_EMAIL, DEFAULT_PASSWORD );
        SecureWSHelper.assertSwitchOrganization( DEFAULT_ORGANIZATION_ID, defaultHttpPort() );

        return ( Self ) this;
    }

    @SuppressWarnings( "unchecked" )
    public Self assertLogin( String login, String password ) {
        SecureWSHelper.assertLogin( login, password, defaultHttpPort() );

        return ( Self ) this;
    }

    @SuppressWarnings( "unchecked" )
    public Self assertLogin( String login, String password, String tfaCode ) {
        SecureWSHelper.assertLogin( login, password, tfaCode, defaultHttpPort() );

        return ( Self ) this;
    }

    @SuppressWarnings( "unchecked" )
    public Self assertLoginIntoOrg( String login, String password, String orgId ) {
        assertLogin( login, password );
        assertSwitchOrganization( orgId );

        return ( Self ) this;
    }

    @SuppressWarnings( "unchecked" )
    public Self assertSwitchOrganization( String orgId ) {
        SecureWSHelper.assertSwitchOrganization( orgId, defaultHttpPort() );

        return ( Self ) this;
    }

    @SuppressWarnings( "unchecked" )
    public Self assertWrongTfaLogin( String login, String password, String tfaCode ) {
        SecureWSHelper.assertWrongTfaLogin( login, password, tfaCode, defaultHttpPort() );

        return ( Self ) this;
    }

    @SuppressWarnings( "unchecked" )
    public Self assertLoginWithFBToken() {
        SecureWSHelper.assertLoginWithFBToken( defaultHttpPort() );

        return ( Self ) this;
    }

    @SuppressWarnings( "unchecked" )
    public Self assertTfaRequiredLogin( String login, String password ) {
        SecureWSHelper.assertTfaRequiredLogin( login, password, defaultHttpPort() );

        return ( Self ) this;
    }

    @SuppressWarnings( "unchecked" )
    public Self assertLoginWithFBTokenWithTfaRequired() {
        SecureWSHelper.assertLoginWithFBTokenWithTfaRequired( defaultHttpPort() );

        return ( Self ) this;
    }

    @SuppressWarnings( "unchecked" )
    public Self assertLoginWithFBTokenWithWrongTfa() {
        SecureWSHelper.assertLoginWithFBTokenWithWrongTfa( defaultHttpPort() );

        return ( Self ) this;
    }

    public void logout() {
        SecureWSHelper.logout( defaultHttpPort() );
    }

    @SuppressWarnings( "unchecked" )
    public Self assertLogout() {
        SecureWSHelper.assertLogout( defaultHttpPort() );

        return ( Self ) this;
    }

    public OrganizationStorage organizationStorage() {
        return service( "oap-account", OrganizationStorage.class );
    }

    public UserStorage userStorage() {
        return service( "oap-account", UserStorage.class );
    }

    public GodMode godMode() {
        return service( "oap-account", GodMode.class );
    }

    public AccountMailman accountMailman() {
        return service( "oap-account", AccountMailman.class );
    }

    public MailQueue mailQueue() {
        return service( "oap-mail", MailQueue.class );
    }

    public String httpUrl( String url ) {
        return HttpAsserts.httpUrl( defaultHttpPort(), url );
    }

    /**
     * @deprecated the default system admin was replaced by god mode ({@link GodMode}). The test admin
     * {@link #DEFAULT_ADMIN_EMAIL} is seeded by the {@link _0001__DefaultOrgAdminUnit} Flamingock change. No-op.
     */
    @Deprecated
    @SuppressWarnings( "unchecked" )
    public Self withDefaultSystemAdmin( String email, String password, String firstName, String lastName, Map<String, String> roles, boolean ro ) {
        return ( Self ) this;
    }

    @SuppressWarnings( "unchecked" )
    public Self withGodMode( boolean enabled ) {
        define( "GOD_MODE_ENABLED", enabled );

        return ( Self ) this;
    }

    @SuppressWarnings( "unchecked" )
    public Self withDefaultOrganization( String id, String name, String description, boolean ro ) {
        define( "DEFAULT_ORGANIZATION_ID", id );
        define( "DEFAULT_ORGANIZATION_NAME", name );
        define( "DEFAULT_ORGANIZATION_DESCRIPTION", description );
        define( "DEFAULT_ORGANIZATION_READ_ONLY", ro );

        return ( Self ) this;
    }

    @Override
    public void after() {
        try {
            assertLogout();
        } catch( AssertionError | Exception e ) {
            if( !e.getMessage().contains( "code = 401" ) ) {
                log.error( e.getMessage(), e );
            }
        }
        super.after();
    }

    public User addUser( String mail, String pass, Map<String, String> roles ) {
        return userStorage().createUser( new User( null, mail, mail, mail, pass, true ), roles, Storage.MODIFIED_BY_SYSTEM ).object.user;
    }

    public User addUser( String mail, String pass, Map<String, String> roles, boolean tfaEnabled ) {
        User user = new User( null, mail, mail, mail, pass, true, tfaEnabled );
        if( tfaEnabled ) {
            user.secretKey = UserProvider.toAccessKey( mail );
        }
        return userStorage().createUser( user, roles, Storage.MODIFIED_BY_SYSTEM ).object.user;
    }

    public UserData addUser( UserData userData ) {
        UserData cloned = Binder.json.clone( userData );
        cloned.user.password = userStorage().hashPassword( cloned.user.password );

        return userStorage().store( cloned, Storage.MODIFIED_BY_SYSTEM );
    }

    @SuppressWarnings( "unchecked" )
    public Self withMailSmtpTransport() {
        withConfResource( getClass(), "/application-account.fixture-mail-smtp.conf" );

        return ( Self ) this;
    }

    public TransportMock getTransportMock() {
        return service( "oap-account-test", TransportMock.class );
    }

    public void removeAllUsersExceptAdmins() {
        UserStorage userStorage = userStorage();
        for( UserData userData : userStorage ) {
            String id = userData.getId();
            String email = userData.getEmail();
            if( _0001__DefaultOrgAdminUnit.SYSTEMADMIN_EMAIL.equalsIgnoreCase( email )
                || _0001__DefaultOrgAdminUnit.ORGADMIN_EMAIL.equalsIgnoreCase( email )
                || DEFAULT_ADMIN_EMAIL.equalsIgnoreCase( email ) ) {
                continue;
            }

            userStorage.delete( id );
        }
    }
}

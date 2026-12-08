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

package oap.ws.account;

import lombok.extern.slf4j.Slf4j;
import oap.storage.Storage;
import oap.ws.WsMethod;
import oap.ws.WsParam;
import oap.ws.sso.JWTExtractor;
import oap.ws.sso.JwtToken;

import java.net.URLEncoder;
import java.util.List;
import java.util.Map;

import static java.nio.charset.StandardCharsets.UTF_8;
import static oap.http.server.nio.HttpServerExchange.HttpMethod.DELETE;
import static oap.http.server.nio.HttpServerExchange.HttpMethod.GET;
import static oap.http.server.nio.HttpServerExchange.HttpMethod.POST;
import static oap.ws.WsParam.From.PATH;

@Slf4j
public class AdminWS {
    private final OrganizationStorage organizationStorage;
    private final UserStorage userStorage;
    private final JWTExtractor jwtExtractor;
    private final GodMode godMode;

    public AdminWS( OrganizationStorage organizationStorage, UserStorage userStorage, JWTExtractor jwtExtractor, GodMode godMode ) {
        this.organizationStorage = organizationStorage;
        this.userStorage = userStorage;
        this.jwtExtractor = jwtExtractor;
        this.godMode = godMode;
    }

    public AdminWS( OrganizationStorage organizationStorage, UserStorage userStorage, JWTExtractor jwtExtractor ) {
        this( organizationStorage, userStorage, jwtExtractor, null );
    }

    @SuppressWarnings( "checkstyle:UnnecessaryParentheses" )
    @WsMethod( method = DELETE, path = "/organizations/{organizationId}", description = "Permanently deletes an organization and detaches or deletes the users that belong only to it" )
    public void deleteOrganization( @WsParam( from = PATH, description = "Id of the organization to delete" )
                                    String organizationId ) {
        log.debug( "permanentlyDeleteOrganization {}", organizationId );

        userStorage
            .select()
            .filter( ud -> ud.accounts.containsKey( organizationId ) || ud.roles.containsKey( organizationId ) )
            .forEach( ud -> {
                if( ( ud.accounts.containsKey( organizationId ) && ud.accounts.size() == 1 )
                    || ( ud.roles.containsKey( organizationId ) && ud.roles.size() == 1 ) ) {
                    log.trace( "permanentlyDeleteOrganization#delete user {}", ud.user.getEmail() );
                    userStorage.delete( ud.user.id );
                } else {
                    log.trace( "permanentlyDeleteOrganization#update user {}", ud.user.getEmail() );
                    userStorage.update( ud.user.id, d -> {
                        d.accounts.remove( organizationId );
                        d.roles.remove( organizationId );
                        return d;
                    }, Storage.MODIFIED_BY_SYSTEM );
                }
            } );

        organizationStorage.delete( organizationId );
    }

    @WsMethod( method = DELETE, path = "/all", description = "Permanently deletes all organizations and users except the default organization" )
    public void deleteAll() {
        List<String> users = userStorage.select()
            .map( u -> u.user.email )
            .toList();

        for( String user : users ) {
            userStorage.delete( user );
        }

        List<String> organizations = organizationStorage.select()
            .filter( o -> !organizationStorage.defaultOrganizationId.equals( o.organization.id ) )
            .map( o -> o.organization.id )
            .toList();

        for( String organization : organizations ) {
            organizationStorage.delete( organization );
        }
    }

    @WsMethod( method = DELETE, path = "/users/{email}", description = "Permanently deletes a user" )
    public void deleteUser( @WsParam( from = PATH, description = "Email of the user to delete" )
                            String email ) {
        log.debug( "permanentlyDeleteUser {}", email );

        userStorage.delete( email );
    }

    @WsMethod( method = GET, path = "/jwt/{jwt}", description = "Decodes a JWT token and returns its claims" )
    public JwtToken decodeJwt( @WsParam( from = PATH, description = "JWT token to decode" )
                               String jwt ) {
        return jwtExtractor.decodeJWT( URLEncoder.encode( jwt, UTF_8 ) );
    }

    @WsMethod( method = GET, path = "/god-mode", description = "Returns whether god mode is enabled" )
    public Map<String, Boolean> godModeStatus() {
        return Map.of( "enabled", godMode != null && godMode.isEnabled() );
    }

    @WsMethod( method = POST, path = "/god-mode/enable", description = "Enables god mode" )
    public Map<String, Boolean> enableGodMode() {
        return setGodModeEnabled( true );
    }

    @WsMethod( method = POST, path = "/god-mode/disable", description = "Disables god mode: pending challenges are dropped, issued god tokens are invalidated" )
    public Map<String, Boolean> disableGodMode() {
        return setGodModeEnabled( false );
    }

    private Map<String, Boolean> setGodModeEnabled( boolean enabled ) {
        if( godMode == null ) {
            throw new IllegalStateException( "god mode is not configured" );
        }

        log.warn( "admin: set god mode enabled = {}", enabled );
        godMode.setEnabled( enabled );

        return Map.of( "enabled", godMode.isEnabled() );
    }
}

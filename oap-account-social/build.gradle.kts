plugins {
    id("oap.java-convention")
}

val oap = libs.versions.oap.get()

dependencies {
    api("oap:oap-ws-sso:$oap")
    api("oap:oap-stdlib:$oap")
    api("oap:oap-ws-openapi-annotations:$oap")

    api(libs.restfb)
    api(libs.google.api.client)
    api(libs.google.oauth.client.jetty)
    api(libs.auth0) {
        exclude(group = "com.fasterxml.jackson.core", module = "jackson-databind")
    }
    api(libs.java.jwt) {
        exclude(group = "com.fasterxml.jackson.core", module = "jackson-databind")
    }
    api(libs.awssdk.cognitoidentity)
    api(libs.awssdk.cognitoidentityprovider)
    api(libs.awssdk.secretsmanager)
    api(libs.gson)
}

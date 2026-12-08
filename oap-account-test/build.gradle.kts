plugins {
    id("oap.java-convention")
}

val oap = libs.versions.oap.get()

dependencies {
    api(project(":oap-account"))
    api(project(":oap-account-api"))

    api("oap:oap-ws-sso:$oap")
    api("oap:oap-stdlib:$oap")
    api("oap:oap-ws-test:$oap")
    api("oap:oap-ws-sso-api:$oap")
    api("oap:oap-storage-mongo-test:$oap")
    api("oap:oap-mail-test:$oap")

    annotationProcessor(libs.flamingock.processor)
}

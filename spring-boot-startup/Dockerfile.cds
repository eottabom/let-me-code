FROM eclipse-temurin:25-jre AS extractor

WORKDIR /build
COPY app-0.0.1-SNAPSHOT.jar application.jar
RUN java -Djarmode=tools -jar application.jar extract --destination /extracted

FROM eclipse-temurin:25-jre

WORKDIR /application
COPY --from=extractor /extracted/ ./

# 이미지 빌드 중 앱을 한 번 시작해 사용한 클래스를 아카이브에 저장한다.
RUN java -XX:ArchiveClassesAtExit=application.jsa \
    -Dspring.context.exit=onRefresh \
    -jar application.jar

EXPOSE 8080
ENTRYPOINT ["java", "-Xlog:cds=info", "-XX:SharedArchiveFile=application.jsa", "-jar", "application.jar"]

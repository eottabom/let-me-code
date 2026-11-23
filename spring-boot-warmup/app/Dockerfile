# 로컬 실험과 같은 JDK(Azul Zulu 25.0.2)로 띄운다.
FROM azul/zulu-openjdk:25.0.2-25.32-jre
WORKDIR /app
COPY build/libs/app-0.0.1-SNAPSHOT.jar app.jar
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]

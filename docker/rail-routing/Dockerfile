# OpenRailRouting has no official image, so it is built from the v1.2 sources.
FROM maven:3.10-eclipse-temurin-21-noble AS build
RUN apt-get update && apt-get install -y --no-install-recommends git
RUN git clone --branch v1.2 --depth 1 --recurse-submodules --shallow-submodules \
	https://github.com/geofabrik/OpenRailRouting.git /src
WORKDIR /src
# Upstream tests need free network ports, so they are skipped here.
RUN mvn -B clean install -DskipTests
# The server listens on localhost only, which is unreachable from outside the container.
# Only the first connector (the API) is opened; the admin connector stays on localhost.
RUN sed -i '0,/bind_host: localhost/s//bind_host: 0.0.0.0/' config.yml \
	&& grep -q 'bind_host: 0.0.0.0' config.yml

FROM eclipse-temurin:21-jre-noble
RUN apt-get update \
	&& apt-get install -y --no-install-recommends curl osmium-tool \
	&& rm -rf /var/lib/apt/lists/*
RUN useradd --system rail && mkdir /data && chown rail /data
WORKDIR /app
COPY --from=build /src/target/railway_routing-1.2.jar railway_routing.jar
COPY --from=build /src/config.yml config.yml
COPY rail.sh rail.sh
# Strip Windows line endings in case the script was checked out with CRLF.
RUN sed -i 's/\r$//' rail.sh && chmod 755 rail.sh
USER rail
EXPOSE 8989
ENTRYPOINT ["/app/rail.sh"]
CMD ["serve"]

# Postern API collection

Two ways to use the files in this folder.

## In Postman

1. Import `postern.postman_collection.json` and `postern.local.postman_environment.json`.
2. Select the environment "Postern local" (or copy it and change `baseUrl` to a deployed server).
3. Run the folder "M2 Identity and tenancy" with the Collection Runner, or send the requests one by one from top to bottom.

Each request stores what the next one needs (token, organization, key id) in collection variables. A new user and organization are created on every run, so the folder can be run again and again.

## From the command line (Newman)

Start the database and the app, then run:

```bash
docker compose up -d
./mvnw -pl postern-server spring-boot:run
npx --yes newman run docs/api/postern.postman_collection.json -e docs/api/postern.local.postman_environment.json
```

All assertions should pass. Interactive documentation is at `/swagger-ui.html` and the OpenAPI description at `/v3/api-docs`.

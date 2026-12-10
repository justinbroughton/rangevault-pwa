// Bind local webpack dev server strictly to 127.0.0.1 (never 0.0.0.0)
if (config.devServer) {
    config.devServer.host = "127.0.0.1";
    config.devServer.allowedHosts = ["localhost", "127.0.0.1"];
}

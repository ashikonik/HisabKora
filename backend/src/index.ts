import { loadConfig } from './config.js';
import { runServer } from './server.js';

const config = loadConfig();
void runServer(config);
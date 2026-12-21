import { bootstrapApplication } from '@angular/platform-browser';
import { appConfig } from './app/app.config';
import { App } from './app/app';
import { followHueInTabIcon } from './app/utils/tab-icon';

followHueInTabIcon();

bootstrapApplication(App, appConfig)
  .catch((err) => console.error(err));

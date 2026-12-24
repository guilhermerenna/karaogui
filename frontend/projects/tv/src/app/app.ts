import { Component, effect, inject } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { RouterOutlet } from '@angular/router';
import { I18nService, usePlaygroundMode } from 'ui';
import { Playground } from './playground';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, Playground],
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App {
  protected readonly playground = usePlaygroundMode();
  private readonly i18n = inject(I18nService);
  private readonly title = inject(Title);

  constructor() {
    effect(() => {
      this.title.setTitle(this.i18n.t('app.tvTitle'));
    });
  }
}

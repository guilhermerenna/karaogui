import { Component, effect, inject, signal } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { RouterOutlet, Router, NavigationEnd } from '@angular/router';
import { filter } from 'rxjs';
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
  displayName = signal<string>('');
  private readonly i18n = inject(I18nService);
  private readonly title = inject(Title);

  constructor(router: Router) {
    effect(() => {
      this.title.setTitle(this.i18n.t('app.phoneTitle'));
    });

    router.events.pipe(filter(e => e instanceof NavigationEnd)).subscribe(() => {
      const raw = sessionStorage.getItem('session');
      this.displayName.set(raw ? (JSON.parse(raw).displayName ?? '') : '');
    });
  }
}

import {
  AfterViewInit,
  Component,
  DestroyRef,
  ElementRef,
  OnInit,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { GameApiService } from 'api';
import type { SessionInfo } from 'contracts';
import { TranslatePipe, TranslationKey } from 'ui';

@Component({
  selector: 'app-join-game',
  imports: [FormsModule, RouterLink, TranslatePipe],
  templateUrl: './join-game.html',
  styleUrl: './join-game.scss',
})
export class JoinGameComponent implements OnInit, AfterViewInit {
  private readonly destroyRef = inject(DestroyRef);
  private readonly nameInput = viewChild<ElementRef<HTMLInputElement>>('nameInput');

  joinCode = '';
  displayName = '';
  loading = signal(false);
  errorKey = signal<TranslationKey | null>(null);

  private viewInitialized = false;
  private shouldFocusName = false;

  constructor(
    private api: GameApiService,
    private router: Router,
    private route: ActivatedRoute,
  ) {}

  ngOnInit() {
    this.route.queryParamMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((params) => {
      const code = params.get('code');
      if (!code) return;
      const sanitized = this.sanitizeCode(code);
      if (!sanitized) return;
      this.joinCode = sanitized;
      if (this.viewInitialized) {
        this.focusNameInput();
      } else {
        this.shouldFocusName = true;
      }
    });
  }

  ngAfterViewInit() {
    this.viewInitialized = true;
    if (this.shouldFocusName) {
      this.shouldFocusName = false;
      this.focusNameInput();
    }
  }

  formatCode(event: Event) {
    const input = event.target as HTMLInputElement;
    input.value = this.sanitizeCode(input.value);
    this.joinCode = input.value;
  }

  canSubmit(): boolean {
    return this.joinCode.trim().length === 6 && this.displayName.trim().length > 0;
  }

  join() {
    if (!this.canSubmit()) return;
    this.loading.set(true);
    this.errorKey.set(null);
    this.api.joinGame(this.joinCode.trim(), this.displayName.trim()).subscribe({
      next: (res) => {
        const session: SessionInfo = {
          gameId: res.gameId,
          token: res.sessionToken,
          displayToken: res.displayToken,
          isHost: false,
          playerId: res.you.playerId,
          displayName: res.you.displayName,
        };
        sessionStorage.setItem('session', JSON.stringify(session));
        this.router.navigate(['/lobby']);
      },
      error: (err: HttpErrorResponse) => {
        this.loading.set(false);
        if (err.status === 404) {
          this.errorKey.set('phone.join.errors.gameNotFound');
        } else if (err.status === 409) {
          this.errorKey.set('phone.join.errors.alreadyStarted');
        } else {
          this.errorKey.set('phone.join.errors.failed');
        }
      },
    });
  }

  private sanitizeCode(raw: string): string {
    return raw.toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 6);
  }

  private focusNameInput() {
    this.nameInput()?.nativeElement.focus();
  }
}

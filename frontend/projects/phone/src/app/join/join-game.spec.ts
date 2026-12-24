import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject, of } from 'rxjs';
import { GameApiService } from 'api';
import { JoinGameComponent } from './join-game';

describe('JoinGameComponent', () => {
  function setup(initialQuery: Record<string, string> = {}) {
    const queryParamMap$ = new BehaviorSubject(convertToParamMap(initialQuery));
    TestBed.configureTestingModule({
      imports: [JoinGameComponent],
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { queryParamMap: queryParamMap$.asObservable() } },
        { provide: GameApiService, useValue: { joinGame: () => of() } },
      ],
    });
    const fixture = TestBed.createComponent(JoinGameComponent);
    document.body.appendChild(fixture.nativeElement);
    fixture.detectChanges();
    return { fixture, queryParamMap$ };
  }

  afterEach(() => {
    document.body.innerHTML = '';
  });

  it('pre-populates joinCode from ?code query param and focuses the name input', () => {
    const { fixture } = setup({ code: 'abc 123' });

    expect(fixture.componentInstance.joinCode).toBe('ABC123');
    const nameInput = fixture.nativeElement.querySelector('#name') as HTMLInputElement;
    expect(document.activeElement).toBe(nameInput);
    fixture.destroy();
  });

  it('leaves joinCode empty and does not focus the name input when ?code is absent', () => {
    const { fixture } = setup({});

    expect(fixture.componentInstance.joinCode).toBe('');
    const nameInput = fixture.nativeElement.querySelector('#name') as HTMLInputElement;
    expect(document.activeElement).not.toBe(nameInput);
    fixture.destroy();
  });
});

import { TestBed } from '@angular/core/testing';
import { Observable, Subject, throwError } from 'rxjs';
import { Label, LabelKind } from '../models/label.model';
import { labelSuggestions, latestSuggestions } from './label-suggestions';

describe('latestSuggestions', () => {
  it('keeps the answer of the last query, and a failure keeps the list', () => {
    const pending: Subject<{ id: string; name: string }[]>[] = [];
    const s = TestBed.runInInjectionContext(() =>
      latestSuggestions((q: string) => {
        if (q === 'fail') return throwError(() => new Error('x'));
        const response = new Subject<{ id: string; name: string }[]>();
        pending.push(response);
        return response;
      }),
    );
    s.search('se');
    s.search('sel');
    pending[1].next([{ id: '2', name: 'Peter Sellers' }]);
    pending[0].next([{ id: '1', name: 'Steven Seagal' }]);
    expect(s.list()).toEqual([{ id: '2', name: 'Peter Sellers' }]);
    s.search('fail');
    expect(s.list()).toEqual([{ id: '2', name: 'Peter Sellers' }]);
  });
});

describe('labelSuggestions', () => {
  /** A fake label search whose responses the test sends in any order. */
  function fakeSearch() {
    const pending: { kind: LabelKind; q: string; response: Subject<Label[]> }[] = [];
    const search = (kind: LabelKind, q: string): Observable<Label[]> => {
      const response = new Subject<Label[]>();
      pending.push({ kind, q, response });
      return response;
    };
    return { search, pending };
  }

  function create(search: (kind: LabelKind, q: string) => Observable<Label[]>) {
    return TestBed.runInInjectionContext(() => labelSuggestions(search));
  }

  it('keeps the suggestions of the last query when an earlier response arrives later', () => {
    const fake = fakeSearch();
    const s = create(fake.search);
    s.search('tag', 'dr');
    s.search('tag', 'dra');
    const [first, second] = fake.pending;
    second.response.next([{ id: '2', name: 'drama' }]);
    first.response.next([{ id: '1', name: 'dread' }]);
    expect(s.tags()).toEqual([{ id: '2', name: 'drama' }]);
  });

  it('keeps tags and genres apart', () => {
    const fake = fakeSearch();
    const s = create(fake.search);
    s.search('tag', 'c');
    s.search('genre', 'c');
    expect(fake.pending.map((p) => [p.kind, p.q])).toEqual([
      ['tag', 'c'],
      ['genre', 'c'],
    ]);
    fake.pending[0].response.next([{ id: 't', name: 'comfort watch' }]);
    fake.pending[1].response.next([{ id: 'g', name: 'Crime' }]);
    expect(s.tags()).toEqual([{ id: 't', name: 'comfort watch' }]);
    expect(s.genres()).toEqual([{ id: 'g', name: 'Crime' }]);
  });

  it('step 21: keeps studios and networks apart from the genres', () => {
    const fake = fakeSearch();
    const s = create(fake.search);
    s.search('studio', 'a');
    s.search('network', 'a');
    expect(fake.pending.map((p) => p.kind)).toEqual(['studio', 'network']);
    fake.pending[0].response.next([{ id: 's', name: 'A24' }]);
    fake.pending[1].response.next([{ id: 'n', name: 'AMC' }]);
    expect(s.studios()).toEqual([{ id: 's', name: 'A24' }]);
    expect(s.networks()).toEqual([{ id: 'n', name: 'AMC' }]);
    expect(s.genres()).toEqual([]);
  });

  it('a failed search leaves the suggestions as they were and later searches still work', () => {
    let fail = true;
    const s = create((_kind, q) => (fail ? throwError(() => new Error('down')) : new Observable<Label[]>((o) => o.next([{ id: '1', name: q }]))));
    s.search('tag', 'x');
    expect(s.tags()).toEqual([]);
    fail = false;
    s.search('tag', 'y');
    expect(s.tags()).toEqual([{ id: '1', name: 'y' }]);
  });
});

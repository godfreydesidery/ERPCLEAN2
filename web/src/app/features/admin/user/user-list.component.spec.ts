import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { OrganisationService } from '../organisation/organisation.service';
import { User } from '../models/user.model';
import { UserListComponent } from './user-list.component';
import { UserService } from './user.service';

describe('UserListComponent — disable() confirmation', () => {
  const user = { id: '1', uid: 'U1', username: 'jdoe', displayName: 'J Doe', status: 'ACTIVE' } as unknown as User;

  function setup(answer: boolean) {
    const userService = {
      list: vi.fn(() => of([user])),
      disable: vi.fn(() => of({ ...user, status: 'DISABLED' })),
    };
    TestBed.configureTestingModule({
      providers: [
        { provide: UserService, useValue: userService },
        { provide: OrganisationService, useValue: { current: vi.fn(() => of({ alias: null })) } },
        { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
        { provide: ConfirmService, useValue: { confirm: () => Promise.resolve(answer) } },
      ],
    });
    const comp = TestBed.createComponent(UserListComponent).componentInstance;
    return { comp, userService };
  }

  afterEach(() => TestBed.resetTestingModule());

  it('does not disable the user when the answer is "no"', async () => {
    const { comp, userService } = setup(false);

    await comp.disable(user);

    expect(userService.disable).not.toHaveBeenCalled();
    expect(comp.busyUid()).toBeNull();
  });

  it('disables the user when the answer is "yes"', async () => {
    const { comp, userService } = setup(true);

    await comp.disable(user);

    expect(userService.disable).toHaveBeenCalledWith('U1');
  });
});

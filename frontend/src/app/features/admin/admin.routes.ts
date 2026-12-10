import { Routes } from '@angular/router';
import { provideEffects } from '@ngrx/effects';
import { provideState } from '@ngrx/store';

import { categoryProposalsGuard } from '../../core/auth/auth.guard';
import { CategoryProposalsComponent } from './category-proposals/category-proposals.component';
import { AdminUsersEffects } from './store/admin-users.effects';
import { adminUsersFeature } from './store/admin-users.feature';
import { UserDetailComponent } from './user-detail/user-detail.component';
import { UserListComponent } from './user-list/user-list.component';

export const ADMIN_ROUTES: Routes = [
  {
    path: '',
    providers: [provideState(adminUsersFeature), provideEffects(AdminUsersEffects)],
    children: [
      {
        path: 'users',
        title: 'titles.users',
        component: UserListComponent,
        children: [{ path: ':id', title: 'titles.user', component: UserDetailComponent }],
      },
      {
        path: 'category-proposals',
        title: 'titles.categoryProposals',
        canActivate: [categoryProposalsGuard],
        component: CategoryProposalsComponent,
      },
      { path: '', redirectTo: 'users', pathMatch: 'full' },
    ],
  },
];

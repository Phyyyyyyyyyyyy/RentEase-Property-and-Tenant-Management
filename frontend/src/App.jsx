import { Navigate, Route, Routes } from 'react-router';
import AppLayout from './shared/components/AppLayout';
import { dashboardPath, GuestOnly, RequireAuth } from './shared/components/guards';
import { useAuth } from './shared/context/AuthContext';
import ReferralCodes from './admin/ReferralCodes';
import UserFormPage from './admin/UserForm';
import UserList from './admin/UserList';
import Login from './accounts/Login';
import Register from './accounts/Register';
import { AdminDashboard, ManagerDashboard, OwnerDashboard, TenantDashboard } from './accounts/Dashboards';
import NotFound, { PublicNotFound } from './shared/components/NotFound';
import Privacy from './legal/Privacy';
import Terms from './legal/Terms';
import Welcome from './accounts/Welcome';
import Notifications from './payments/Notifications';
import Finances from './properties/Finances';
import OwnerApplications from './leasing/OwnerApplications';
import OwnerPayments from './payments/OwnerPayments';
import OwnerTenancy from './payments/OwnerTenancy';
import PropertyFormPage from './properties/PropertyForm';
import PropertyImport from './properties/PropertyImport';
import PropertyList from './properties/PropertyList';
import PropertyManage from './properties/PropertyManage';
import { UnitCreate, UnitEdit } from './properties/UnitForm';
import Profile from './accounts/Profile';
import Receipt from './payments/Receipt';
import Statement from './payments/Statement';
import ProfileEdit from './accounts/ProfileEdit';
import Browse from './properties/Browse';
import EditApplication from './leasing/EditApplication';
import MyApplications from './leasing/MyApplications';
import PropertyDetail from './properties/PropertyDetail';
import TenantPayments from './payments/TenantPayments';
import Wallet from './payments/Wallet';

const role = (roles, element) => <RequireAuth roles={roles}>{element}</RequireAuth>;

function Home() {
  const { user } = useAuth();
  return <Navigate to={user ? dashboardPath(user) : '/login'} replace />;
}

export default function App() {
  const { user, loadError } = useAuth();

  if (loadError) {
    return (
      <div className="grid min-h-screen place-items-center p-6 text-center">
        <div>
          <h1 className="text-xl font-bold">Can't reach the RentEase server</h1>
          <p className="text-sm text-slate-500">{loadError.message} Start the API (run.bat, or mvnw spring-boot:run in backend-java/), then reload this page.</p>
        </div>
      </div>
    );
  }
  if (user === undefined) return null; // checking the session

  return (
    <Routes>
      <Route path="/" element={<Home />} />
      <Route path="/login" element={<GuestOnly><Login /></GuestOnly>} />
      <Route path="/register" element={<GuestOnly><Register /></GuestOnly>} />
      <Route path="/privacy" element={<Privacy />} />
      <Route path="/terms" element={<Terms />} />

      <Route element={<RequireAuth><AppLayout /></RequireAuth>}>
        <Route path="/dashboard" element={<Home />} />
        <Route path="/dashboard/admin" element={role(['admin'], <AdminDashboard />)} />
        <Route path="/dashboard/owner" element={role(['owner'], <OwnerDashboard />)} />
        <Route path="/dashboard/tenant" element={role(['tenant'], <TenantDashboard />)} />
        <Route path="/dashboard/manager" element={role(['manager'], <ManagerDashboard />)} />
        <Route path="/welcome" element={<Welcome />} />
        <Route path="/profile" element={<Profile />} />
        <Route path="/profile/edit" element={<ProfileEdit />} />
        <Route path="/notifications" element={<Notifications />} />
        <Route path="/wallet" element={role(['tenant', 'owner'], <Wallet />)} />

        {/* Admin */}
        <Route path="/admin/users" element={role(['admin'], <UserList />)} />
        <Route path="/admin/users/new" element={role(['admin'], <UserFormPage />)} />
        <Route path="/admin/users/:id/edit" element={role(['admin'], <UserFormPage />)} />
        <Route path="/admin/referral-codes" element={role(['admin'], <ReferralCodes />)} />

        {/* Tenant */}
        <Route path="/browse" element={role(['tenant'], <Browse />)} />
        <Route path="/browse/:id" element={role(['tenant'], <PropertyDetail />)} />
        <Route path="/applications" element={role(['tenant'], <MyApplications />)} />
        <Route path="/applications/:id/edit" element={role(['tenant'], <EditApplication />)} />
        <Route path="/payments" element={role(['tenant'], <TenantPayments />)} />
        <Route path="/payments/receipt/:id" element={role(['tenant', 'owner', 'manager'], <Receipt />)} />
        <Route path="/payments/statement/:id" element={role(['tenant', 'owner', 'manager'], <Statement />)} />

        {/* Property owner (and Property Manager, for the properties they manage) */}
        <Route path="/owner/properties" element={role(['owner', 'manager'], <PropertyList />)} />
        <Route path="/owner/properties/new" element={role(['owner'], <PropertyFormPage />)} />
        <Route path="/owner/properties/import" element={role(['owner'], <PropertyImport />)} />
        <Route path="/owner/properties/:id" element={role(['owner', 'manager'], <PropertyManage />)} />
        <Route path="/owner/properties/:id/edit" element={role(['owner'], <PropertyFormPage />)} />
        <Route path="/owner/properties/:propertyId/units/new" element={role(['owner'], <UnitCreate />)} />
        <Route path="/owner/properties/units/:id/edit" element={role(['owner'], <UnitEdit />)} />
        <Route path="/owner/applications" element={role(['owner', 'manager'], <OwnerApplications />)} />
        <Route path="/owner/payments" element={role(['owner', 'manager'], <OwnerPayments />)} />
        <Route path="/owner/finances" element={role(['owner'], <Finances />)} />
        <Route path="/owner/payments/tenancy/:id" element={role(['owner', 'manager'], <OwnerTenancy />)} />

        {user && <Route path="*" element={<NotFound />} />}
      </Route>
      {!user && <Route path="*" element={<PublicNotFound />} />}
    </Routes>
  );
}

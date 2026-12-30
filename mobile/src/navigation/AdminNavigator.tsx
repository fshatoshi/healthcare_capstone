import React from 'react';
import { createBottomTabNavigator } from '@react-navigation/bottom-tabs';
import { AuditLogScreen } from '../screens/admin/AuditLogScreen';
import { AdminSettingsScreen } from '../screens/admin/AdminSettingsScreen';
import { CustomTabBar } from '../components/common/CustomTabBar';

const Tab = createBottomTabNavigator();

const TAB_ROUTES = [
  { key: 'Audit', name: 'Audit', icon: 'list-outline' as const, iconFocused: 'list' as const, label: 'Journal' },
  { key: 'Settings', name: 'Settings', icon: 'settings-outline' as const, iconFocused: 'settings' as const, label: 'Compte' },
];

// AdminDashboard, UserManagement et AIModuleConfig sont des maquettes sans backend :
// ils ne sont pas proposés tant qu'ils n'affichent pas de vraies données.
export const AdminNavigator = () => {
  return (
    <Tab.Navigator
      screenOptions={{ headerShown: false }}
      tabBar={(props) => <CustomTabBar {...props} tabRoutes={TAB_ROUTES} />}
    >
      <Tab.Screen name="Audit" component={AuditLogScreen} />
      <Tab.Screen name="Settings" component={AdminSettingsScreen} />
    </Tab.Navigator>
  );
};

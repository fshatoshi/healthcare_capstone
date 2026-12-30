import React from 'react';
import { View, Text, StyleSheet, ScrollView, StatusBar } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { colors, typography } from '../../theme';
import { GreenCard } from '../../components/common/GreenCard';
import { SectionHeader } from '../../components/common/SectionHeader';
import { GoldButton } from '../../components/common/Buttons';
import { useAppDispatch, useAppSelector } from '../../store';
import { logout } from '../../store/slices/authSlice';

interface AdminSettingsScreenProps {
  navigation: any;
}

export const AdminSettingsScreen: React.FC<AdminSettingsScreenProps> = () => {
  const dispatch = useAppDispatch();
  const { firstName, lastName } = useAppSelector(s => s.auth);

  return (
    <SafeAreaView style={styles.container} edges={['top']}>
      <StatusBar barStyle="light-content" backgroundColor={colors.bgPrimary} />

      <View style={styles.header}>
        <Text style={styles.title}>Compte</Text>
      </View>
      <ScrollView contentContainerStyle={styles.scroll} showsVerticalScrollIndicator={false}>
        <SectionHeader title="Compte admin" />
        <GreenCard>
          <View style={styles.infoRow}>
            <Text style={styles.infoLabel}>Nom</Text>
            <Text style={styles.infoValue}>{firstName} {lastName}</Text>
          </View>
          <View style={[styles.infoRow, styles.border]}>
            <Text style={styles.infoLabel}>Rôle</Text>
            <Text style={[styles.infoValue, { color: colors.gold }]}>ADMIN</Text>
          </View>
        </GreenCard>

        <GoldButton
          title="Se déconnecter"
          onPress={() => dispatch(logout())}
          style={{ marginTop: 32, backgroundColor: 'transparent', borderWidth: 1, borderColor: colors.danger }}
        />
      </ScrollView>
    </SafeAreaView>
  );
};

const styles = StyleSheet.create({
  container: { flex: 1, backgroundColor: colors.bgPrimary },
  header: {
    paddingHorizontal: 20, paddingVertical: 14,
    borderBottomWidth: 1, borderBottomColor: '#1A9B6C22',
  },
  title: { ...typography.h3, color: colors.textPrimary },
  scroll: { paddingHorizontal: 20, paddingTop: 20, paddingBottom: 60 },
  infoRow: { flexDirection: 'row', justifyContent: 'space-between', paddingVertical: 12 },
  border: { borderTopWidth: 1, borderTopColor: '#1A9B6C1A' },
  infoLabel: { ...typography.bodySmall, color: colors.textMuted },
  infoValue: { ...typography.body, color: colors.textPrimary, fontFamily: 'Inter_500Medium', fontSize: 13 },
});

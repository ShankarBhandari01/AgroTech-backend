export type FarmerStatus = 'Active' | 'Inactive' | 'Suspended';

export interface Farmer {
  id: string;
  tenantId: string;

  firstName: string;
  lastName: string;

  phone: string | null;

  location: string;
  state: string;
  lga: string;

  farmSize: string;

  status: FarmerStatus;

  profilePicture: string;

  createdAt: string;

  age?: number;
  crops?: string[];

  latitude?: number;
  longitude?: number;
}

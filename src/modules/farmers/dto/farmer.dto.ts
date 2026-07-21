
export interface Farmer {
  id: string;
  tenantId: string;
  firstName: string;
  lastName: string;
  phone: string;
  location: string;
  state: string;
  lga: string;
  farmSize: string;
  status: string;
  profilePicture: string;
  createdAt: string;
  age?: number;
  crops?: string[];
  latitude?: number;
  longitude?: number;
}

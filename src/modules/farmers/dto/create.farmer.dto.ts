export class CreateFarmerDto {
  readonly firstName!: string;
  readonly lastName!: string;
  readonly email!: string;
  readonly phoneNumber!: string;
  readonly location!: string;
  readonly farmSize!: string;
  readonly state!: string;
  readonly cropType!: string;
  readonly lga!: string;
  readonly status?: string; // Optional field for farmer status
  readonly profilePicture?: string; // Optional field for profile picture URL
}
